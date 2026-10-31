package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.view.MyRosterSummary;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 내 근무(기획 2-4절 "이번 주 내 근무 뭐야?", "다음 근무 언제야?", "이번 달 몇 번 일해?", "주말 몇 번이야?", "지난달 근무 몇 번이었어?", "10월에 야간
 * 몇 번 했어?") — 게시된 근무만, 기간을 말하면 끝난 근무표까지 그 기간에 걸친 근무표마다 세고 둘 이상이면 합도 센다. 앱의 내 근무 요약과 같은
 * {@link ViewPublishedRoster#mine}(근무하는 사람만)으로. 기간 안의 근무와 그 수(근무일수·주말·야간), 다음 근무, 근무표 전체 수를 센다 — 세는
 * 것은 코드가 한다.
 */
@RequiredArgsConstructor
public final class ListMyShiftsTool implements AgentTool {
    /** 기간을 말하지 않았을 때 — 오늘부터 일주일. */
    static final int DEFAULT_DAYS = 7;

    private static final ToolSpec SPEC = new ToolSpec(
            "list_my_shifts",
            "The user's own published shifts between two days, with counts (work days, weekend days, night shifts) and"
                    + " the next shift. Leave the days out for the coming 7 days; a past period (지난달, 10월) reaches"
                    + " finished rosters too.",
            List.of(
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM,
                    RosterPeriod.PARAM,
                    ToolParam.optionalText("from", "first day, YYYY-MM-DD"),
                    ToolParam.optionalText("to", "last day, YYYY-MM-DD")),
            "내 근무 보는 중");

    private final RosterDesk desk;
    private final ViewPublishedRoster published;
    private final Clock clock;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    // 남의 글을 내지 않는다(TurnTaint) — 내 근무와 수, 모임장이 정한 틀(근무표·근무·포지션 이름)뿐이다.

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        // "다음 주"·"지난달"은 코드가 날짜로 편다 — 주 시작은 앱의 설정, 오늘은 그 사람의 시간대.
        Optional<RosterPeriod> period =
                RosterPeriod.of(input, context, LocalDate.now(clock.withZone(desk.zoneOf(context))));
        Optional<LocalDate> from = period.map(RosterPeriod::from).or(() -> RosterDesk.optionalDate(input, "from"));
        Optional<LocalDate> to = period.map(RosterPeriod::to).or(() -> RosterDesk.optionalDate(input, "to"));
        if (from.isPresent() && to.isPresent() && to.get().isBefore(from.get())) {
            throw ToolRejectedException.invalidInput("to is before from");
        }
        // 기간을 말하면 그 기간에 걸친 근무표(끝난 것까지), 말하지 않으면 지금 근무표만 — 앞으로 일주일을 센다.
        List<RosterDesk.Seat> seats = desk.all(context, input, RosterDesk.Need.MY_SHIFTS).stream()
                .filter(seat -> from.isEmpty()
                        ? !seat.finished()
                        : !seat.roster().endDate().isBefore(from.get())
                                && !seat.roster().startDate().isAfter(to.orElse(from.get())))
                .toList();
        // 사람이 말하지 않은 기간에 근무표가 없으면 지금 근무표 전체로 본다("이번 근무표 주말 몇 번?"에 모델이 이번 달을 넣었다, 실측 10-31).
        boolean wholeRoster = seats.isEmpty() && from.isPresent() && RosterPeriod.notStatedIn(context.turnText());
        if (wholeRoster) {
            seats = desk.all(context, input, RosterDesk.Need.MY_SHIFTS).stream()
                    .filter(seat -> !seat.finished())
                    .toList();
        }
        if (seats.isEmpty()) {
            return RosterDesk.refusal("NO_PUBLISHED_SHIFTS", "게시된 내 근무표를 찾지 못했어요.");
        }
        Instant now = clock.instant();
        List<ToolEntity> found = new ArrayList<>();
        int[] total = new int[3];
        for (RosterDesk.Seat seat : seats) {
            LocalDate start = wholeRoster ? seat.roster().startDate() : from.orElse(desk.today(context, seat.roster()));
            LocalDate end = wholeRoster
                    ? seat.roster().endDate()
                    : to.orElse(from.isPresent() ? start : start.plusDays(DEFAULT_DAYS - 1));
            if (end.isBefore(start)) {
                throw ToolRejectedException.invalidInput("to is before from");
            }
            MyRosterSummary mine;
            try {
                mine = published.mine(
                        context.principal().userId(), seat.roster().id());
            } catch (DomainException hidden) {
                continue;
            }
            Map<String, Object> fields = fieldsOf(seat.roster(), mine, start, end, now);
            if (seat.finished()) {
                fields.put("finished", true);
            }
            total[0] += (int) fields.get("work_days");
            total[1] += (int) fields.get("weekend_days");
            total[2] += (int) fields.get("night_shifts");
            found.add(desk.entityOf(seat, fields));
        }
        if (found.size() > 1) {
            // 기간이 근무표 둘에 걸치면 합도 코드가 센다 — 모델이 더하지 않게.
            Map<String, Object> sum = new LinkedHashMap<>();
            sum.put("work_days", total[0]);
            sum.put("weekend_days", total[1]);
            sum.put("night_shifts", total[2]);
            return new ToolOutput(found, Map.of("total_in_period", sum));
        }
        return ToolOutput.of(found);
    }

    private static Map<String, Object> fieldsOf(
            Roster roster, MyRosterSummary mine, LocalDate start, LocalDate end, Instant now) {
        List<Map<String, Object>> shifts = new ArrayList<>();
        int weekend = 0;
        int nights = 0;
        Set<LocalDate> days = new HashSet<>();
        List<RosterAssignment> sorted = mine.cells().stream()
                .sorted(Comparator.comparing(RosterAssignment::date)
                        .thenComparing(
                                cell -> roster.rules().shift(cell.shiftId()).start()))
                .toList();
        for (RosterAssignment cell : sorted) {
            if (cell.date().isBefore(start) || cell.date().isAfter(end)) {
                continue;
            }
            ShiftType shift = roster.rules().shift(cell.shiftId());
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("day", RosterDesk.dayLabel(cell.date()));
            line.put("shift", RosterDesk.cellLabel(roster.rules(), cell));
            line.put("hours", RosterDesk.hours(shift));
            shifts.add(line);
            if (days.add(cell.date())
                    && (cell.date().getDayOfWeek() == DayOfWeek.SATURDAY
                            || cell.date().getDayOfWeek() == DayOfWeek.SUNDAY)) {
                weekend++;
            }
            if (shift.night()) {
                nights++;
            }
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("from", RosterDesk.dayLabel(start));
        fields.put("to", RosterDesk.dayLabel(end));
        fields.put("shifts", shifts);
        fields.put("work_days", days.size());
        fields.put("weekend_days", weekend);
        fields.put("night_shifts", nights);
        sorted.stream()
                .filter(cell -> roster.rules()
                        .shift(cell.shiftId())
                        .endOn(cell.date())
                        .atZone(roster.timezone())
                        .toInstant()
                        .isAfter(now))
                .findFirst()
                .ifPresent(next -> fields.put(
                        "next_shift",
                        RosterDesk.dayLabel(next.date()) + " " + RosterDesk.cellLabel(roster.rules(), next) + " "
                                + RosterDesk.hours(roster.rules().shift(next.shiftId()))));
        Map<String, Object> whole = new LinkedHashMap<>();
        whole.put("work_days", mine.workDays());
        whole.put("weekend_days", mine.weekendDays());
        whole.put("night_shifts", mine.nightShifts());
        fields.put("whole_roster", whole);
        return fields;
    }
}
