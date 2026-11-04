package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 칸 하나를 누가 채울 수 있나(2-1절 "12일 근무 누가 대신할 수 있어?") — 모임장만, 앱의 부족 경고 시트와 같은 {@link CheckRoster#candidates}의
 * 네 갈래(바로 가능 · 맞바꾸기 · 조건 위반 · 넣을 수 없음). 넣을 수 없는 사람 중 "안 돼요"를 낸 사람은 물어볼 수 있다.
 */
@RequiredArgsConstructor
public final class ListRosterCandidatesTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_roster_candidates",
            "Who could fill one shift on one day, for the group leader, in four groups: can add, can move from another"
                    + " shift, would break a rule, cannot (with why; people who said 안 돼요 can be asked).",
            List.of(
                    ToolParam.text("date", "the day, " + RosterDesk.DAY_FORMAT),
                    ToolParam.text("shift", "the shift name (오픈, 마감)"),
                    ToolParam.optionalText("position", "the position name, when the roster has several"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "넣을 사람 찾는 중");

    private final RosterDesk desk;
    private final CheckRoster check;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·하고 싶은 말·근무 바꾸기의 말·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        LocalDate date = desk.dayOf(context, input.requireText("date"));
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Roster roster = seat.roster();
        List<ShiftType> shifts = RosterDesk.shifts(roster.rules(), input.requireText("shift"));
        if (shifts.size() != 1) {
            return shifts.isEmpty()
                    ? RosterDesk.refusal("NO_SUCH_SHIFT", "근무표에 없는 근무 시간대예요.")
                    : desk.choose(
                            context,
                            "어느 근무예요?",
                            shifts.stream()
                                    .map(shift -> new RosterDesk.Choice(shift.name(), shift.name() + "요"))
                                    .toList());
        }
        Optional<String> position = RosterDesk.positionOf(
                roster.rules(), input.text("position").filter(text -> !text.isBlank()), List.of());
        if (roster.rules().hasPositions() && position.isEmpty()) {
            return desk.choose(
                    context,
                    "어느 포지션이에요?",
                    roster.rules().positions().stream()
                            .limit(RosterDesk.MAX_CHOICES)
                            .map(one -> new RosterDesk.Choice(one.name(), one.name() + "요"))
                            .toList());
        }
        CellCandidates found;
        try {
            found = check.candidates(
                    context.principal().userId(),
                    roster.id(),
                    date,
                    shifts.getFirst().id(),
                    position.orElse(null));
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        MemberAccounts accounts = found.accounts();
        Map<UUID, String> names = desk.memberNames(
                accounts,
                found.candidates().stream()
                        .map(candidate -> accounts.userIdOf(candidate.memberId()))
                        .toList());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("day", RosterDesk.dayLabel(date));
        fields.put(
                "shift", RosterDesk.cellLabel(roster.rules(), shifts.getFirst().id(), position.orElse(null)));
        fields.put("needed", found.required());
        fields.put("assigned", found.assigned());
        for (CandidateKind kind : CandidateKind.values()) {
            fields.put(
                    kind.name().toLowerCase(Locale.ROOT),
                    found.candidates().stream()
                            .filter(candidate -> candidate.kind() == kind)
                            .map(candidate -> lineOf(roster, candidate, accounts, names))
                            .toList());
        }
        return ToolOutput.of(List.of(desk.entityOf(seat, fields)));
    }

    private Map<String, Object> lineOf(
            Roster roster, Candidate candidate, MemberAccounts accounts, Map<UUID, String> names) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("name", names.getOrDefault(accounts.userIdOf(candidate.memberId()), ""));
        line.put("shifts_now", candidate.shifts());
        if (!candidate.breaks().isEmpty()) {
            line.put(
                    "breaks",
                    candidate.breaks().stream().map(RosterDesk::conditionLabel).toList());
        }
        if (candidate.swap() != null) {
            line.put(
                    "moves_from",
                    RosterDesk.cellLabel(
                            roster.rules(),
                            candidate.swap().fromShiftId(),
                            candidate.swap().fromPositionId()));
        }
        if (candidate.reason() != null) {
            line.put("why_not", RosterDesk.conditionLabel(candidate.reason()));
        }
        if (candidate.askable()) {
            line.put("can_ask", true);
        }
        return line;
    }
}
