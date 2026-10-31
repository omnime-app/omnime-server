package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterPeriod;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ShiftDesk.MyShift;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;

/**
 * 근무·연장 합계("이번 달 병원 연장 몇 시간이야?", "11월 근무 몇 시간 했어?") — 앱의 근무 요약 시트와 같은 값(연장 기획 Q5·Q9). 세는 것은 코드다.
 *
 * <ul>
 *   <li>같은 근무 종류끼리 센다. 모임 근무는 근무 종류가 아니라 모임마다 한 줄이다.
 *   <li>근무 시간 = 근무 길이 − 휴게 시간. 개인 근무의 휴게는 넣을 때 일정에 복사한 값이다(없으면 0) — 앱 합계와 같다.
 *   <li>그 기간에 <b>시작한</b> 근무만(10월 31일 나이트는 10월). 앞으로의 근무도 센다(계획 포함) — 지난 근무 시간도 따로 싣는다.
 *   <li>연장은 남긴 것만 센다. 근무 종료 후 연장은 근무 시간에 더하지 않고 따로 싣는다.
 * </ul>
 */
public final class GetShiftTotalsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_shift_totals",
            "Totals of the user's own shifts that start in a period (default this month), per personal shift category and"
                    + " per group: work days, work hours (break taken out), hours already worked, overtime recorded.",
            List.of(
                    RosterPeriod.PARAM,
                    ToolParam.optionalText("from", "first day, YYYY-MM-DD, for another span"),
                    ToolParam.optionalText("to", "last day, YYYY-MM-DD"),
                    ToolParam.optionalRef(
                                    "category",
                                    AssistantKinds.SHIFT_CATEGORY,
                                    "one shift category, if the user named one")
                            .narrowing()),
            "근무 시간 세는 중");

    private final ShiftDesk desk;
    private final ShiftOvertimes overtimes;
    private final Clock clock;

    public GetShiftTotalsTool(ShiftDesk desk, ShiftOvertimes overtimes, Clock clock) {
        this.desk = desk;
        this.overtimes = overtimes;
        this.clock = clock;
    }

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        ZoneId zone = desk.roster().zoneOf(context);
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Optional<RosterPeriod> period = RosterPeriod.of(input, context, today);
        LocalDate from = period.map(RosterPeriod::from)
                .or(() -> RosterDesk.optionalDate(input, "from"))
                .orElse(YearMonth.from(today).atDay(1));
        LocalDate to = period.map(RosterPeriod::to)
                .or(() -> RosterDesk.optionalDate(input, "to"))
                .orElse(
                        period.isEmpty()
                                        && RosterDesk.optionalDate(input, "from")
                                                .isPresent()
                                ? from
                                : YearMonth.from(from).atEndOfMonth());
        if (to.isBefore(from)) {
            throw ToolRejectedException.invalidInput("to is before from");
        }
        Optional<UUID> category = input.optionalRef("category");
        Set<UUID> shiftCategories = new HashSet<>();
        desk.categories(me).forEach(found -> shiftCategories.add(found.id()));

        Instant start = from.minusDays(1).atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(2).atStartOfDay(zone).toInstant();
        List<MyShift> shifts = desk.shiftsBetween(me, start, end).stream()
                .filter(shift -> !shift.date().isBefore(from) && !shift.date().isAfter(to))
                .filter(shift -> shift.team() || shiftCategories.contains(shift.categoryId()))
                .filter(shift -> category.isEmpty() || category.get().equals(shift.categoryId()))
                .toList();
        if (shifts.isEmpty()) {
            Map<String, Object> notes = new LinkedHashMap<>();
            notes.put("from", RosterDesk.dayLabel(from));
            notes.put("to", RosterDesk.dayLabel(to));
            notes.put("not_done", "NO_SHIFTS_IN_PERIOD");
            notes.put("message", "그 기간의 근무를 찾지 못했어요.");
            return new ToolOutput(List.of(), notes);
        }
        Map<UUID, ShiftOvertime> recorded =
                overtimes.mineOf(me, shifts.stream().map(MyShift::id).toList());
        Instant now = clock.instant();
        Map<String, Total> totals = new LinkedHashMap<>();
        for (MyShift shift : shifts) {
            String key = shift.team() ? "team:" + shift.teamId() : "category:" + shift.categoryId();
            Total total = totals.computeIfAbsent(key, ignored -> new Total(shift));
            total.add(shift, Optional.ofNullable(recorded.get(shift.id())), now);
        }
        // 합계는 참조가 아니라 줄로 싣는다 — 다시 가리킬 것이 아니고, 근무 종류 참조는 list_shift_types가 준다.
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Total total : totals.values()) {
            lines.add(total.line());
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("from", RosterDesk.dayLabel(from));
        notes.put("to", RosterDesk.dayLabel(to));
        notes.put(
                "counts", "shifts that start in the period; work hours exclude breaks; overtime is what was recorded");
        notes.put("totals", lines);
        return new ToolOutput(List.of(), notes);
    }

    /** 근무 종류 하나 또는 모임 하나의 합. */
    private static final class Total {
        private final MyShift first;
        private final Set<LocalDate> days = new HashSet<>();
        private int shifts;
        private int worked;
        private int workedPast;
        private int overtime;
        private int overtimeShifts;

        Total(MyShift first) {
            this.first = first;
        }

        void add(MyShift shift, Optional<ShiftOvertime> overtimeOf, Instant now) {
            shifts++;
            days.add(shift.date());
            worked += shift.workedMinutes();
            if (!shift.end().isAfter(now)) {
                workedPast += shift.workedMinutes();
            }
            if (overtimeOf.isPresent()) {
                overtime += overtimeOf.get().minutes();
                overtimeShifts++;
            }
        }

        Map<String, Object> line() {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("kind", first.team() ? "TEAM" : "PERSONAL");
            fields.put(first.team() ? "group" : "category", first.group());
            fields.put("work_days", days.size());
            fields.put("shifts", shifts);
            fields.put("work_hours", ShiftWords.length(worked));
            fields.put("worked_so_far", ShiftWords.length(workedPast));
            fields.put("overtime", overtime == 0 ? "없음" : ShiftWords.length(overtime));
            fields.put("overtime_shifts", overtimeShifts);
            return fields;
        }
    }
}
