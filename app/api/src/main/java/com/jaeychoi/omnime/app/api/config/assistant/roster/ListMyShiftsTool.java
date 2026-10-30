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
 * 내 근무(기획 2-4절 "이번 주 내 근무 뭐야?", "다음 근무 언제야?", "이번 달 몇 번 일해?", "주말 몇 번이야?") — 게시된 근무만, 앱의 내 근무 요약과 같은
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
                    + " the next shift. Leave the days out for the coming week.",
            List.of(
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM,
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

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        List<RosterDesk.Seat> seats = desk.all(context, input, RosterDesk.Need.WORKING_PUBLISHED);
        if (seats.isEmpty()) {
            return RosterDesk.refusal("NO_PUBLISHED_SHIFTS", "게시된 내 근무표를 찾지 못했어요.");
        }
        Optional<LocalDate> from = RosterDesk.optionalDate(input, "from");
        Optional<LocalDate> to = RosterDesk.optionalDate(input, "to");
        Instant now = clock.instant();
        List<ToolEntity> found = new ArrayList<>();
        for (RosterDesk.Seat seat : seats) {
            LocalDate start = from.orElse(desk.today(context, seat.roster()));
            LocalDate end = to.orElse(from.isPresent() ? start : start.plusDays(DEFAULT_DAYS - 1));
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
            found.add(desk.entityOf(seat, fieldsOf(seat.roster(), mine, start, end, now)));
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
