package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.view.PublishedDay;
import com.jaeychoi.omnime.domain.roster.view.TodayShifts;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 그날 누가 일하나(2-4절 "24일 누구랑 일해?", "24일 오픈 누구야?") — 게시된 표를 볼 수 있는 사람만(근무하는 멤버·모임장), 앱의 오늘 근무와 같은
 * {@link ViewPublishedRoster#day}로. 근무할 멤버에게는 차단 관계인 사람이 "멤버"로 보이고 모임장은 늘 이름을 본다.
 */
@RequiredArgsConstructor
public final class GetRosterDayTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_roster_day",
            "Who works on one day of a published roster, shift by shift. Only for the group leader and the people who"
                    + " work on that roster.",
            List.of(
                    ToolParam.text("date", "the day, " + RosterDesk.DAY_FORMAT),
                    ToolParam.optionalText("shift", "a shift name the user said (오픈, 마감); leave out for every shift"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "그날 근무 보는 중");

    private final RosterDesk desk;
    private final ViewPublishedRoster published;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    // 그날 일하는 남의 닉네임이 남의 글이다(TurnTaint) — 사람이 말한 이름 그대로면 새로 읽은 것이 없다.

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        LocalDate date = desk.dayOf(context, input.requireText("date"));
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.VIEW_PUBLISHED, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Roster roster = seat.roster();
        Optional<String> said = input.text("shift").filter(text -> !text.isBlank());
        List<String> wanted = said.map(text -> RosterDesk.shifts(roster.rules(), text).stream()
                        .map(ShiftType::id)
                        .toList())
                .orElse(List.of());
        if (said.isPresent() && wanted.isEmpty()) {
            return RosterDesk.refusal("NO_SUCH_SHIFT", "근무표에 없는 근무 시간대예요.");
        }
        UUID me = context.principal().userId();
        PublishedDay day;
        try {
            day = published.day(me, roster.id(), date);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        MemberAccounts accounts = day.today().accounts();
        List<UUID> people = peopleOf(day.today(), accounts);
        Map<UUID, String> names = desk.shownNames(me, day.owner(), accounts, people);
        List<Map<String, Object>> shifts = new ArrayList<>();
        for (TodayShifts.Shift shift : day.today().shifts()) {
            if (!wanted.isEmpty() && !wanted.contains(shift.shift().id())) {
                continue;
            }
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("shift", shift.shift().name());
            line.put("hours", RosterDesk.hours(shift.shift()));
            line.put(
                    "people",
                    shift.people().stream()
                            .map(cell -> personOf(roster, cell, accounts, names, me))
                            .toList());
            shifts.add(line);
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("day", RosterDesk.dayLabel(date));
        fields.put("shifts", shifts);
        return ToolOutput.of(List.of(desk.entityOf(seat, fields)))
                .withOthersText(
                        context,
                        people.stream()
                                .filter(userId -> !userId.equals(me))
                                .map(userId -> names.getOrDefault(userId, RosterDesk.HIDDEN_NAME))
                                .toList());
    }

    private static Map<String, Object> personOf(
            Roster roster, RosterAssignment cell, MemberAccounts accounts, Map<UUID, String> names, UUID me) {
        UUID userId = accounts.userIdOf(cell.memberId());
        Map<String, Object> person = new LinkedHashMap<>();
        person.put("name", names.getOrDefault(userId, RosterDesk.HIDDEN_NAME));
        roster.rules().position(cell.positionId()).ifPresent(position -> person.put("position", position.name()));
        if (userId.equals(me)) {
            person.put("me", true);
        }
        return person;
    }

    /** 그날 근무하는 사람들(회원 번호). */
    private static List<UUID> peopleOf(TodayShifts today, MemberAccounts accounts) {
        return today.shifts().stream()
                .flatMap(shift -> shift.people().stream())
                .map(cell -> accounts.userIdOf(cell.memberId()))
                .distinct()
                .toList();
    }
}
