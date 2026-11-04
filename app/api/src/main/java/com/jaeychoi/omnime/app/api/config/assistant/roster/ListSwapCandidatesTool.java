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
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidates;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 내 근무 하나를 누구와 바꿀 수 있나(2-5절 "누가 대신해 줄 수 있어?") — 앱의 근무 바꾸기 후보와 같은 {@link RequestRosterSwap#candidates}. 고를 수
 * 있는 사람과 고를 수 없는 사람의 까닭을 코드가 가르고, 차단 관계인 사람은 처음부터 없다.
 */
@RequiredArgsConstructor
public final class ListSwapCandidatesTool implements AgentTool {
    static final ToolParam KIND = ToolParam.optionalText(
            "kind", "SWAP (trade with someone's shift), GIVE (to someone off that day) or OPEN_CALL (ask everyone)");

    private static final ToolSpec SPEC = new ToolSpec(
            "list_swap_candidates",
            "Who the user could swap or give one of their own published shifts to, with who cannot and why.",
            List.of(
                    ToolParam.text("date", "the day of the user's shift, " + RosterDesk.DAY_FORMAT),
                    ToolParam.optionalText("shift", "the user's shift name that day, when they work twice"),
                    KIND,
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "바꿀 사람 찾는 중");

    private final RosterDesk desk;
    private final ViewPublishedRoster published;
    private final RequestRosterSwap requests;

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
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.WORKING_PUBLISHED, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Mine mine = myShift(desk, published, context, seat, date, input.text("shift"));
        if (mine.stop().isPresent()) {
            return mine.stop().get();
        }
        RosterAssignment cell = mine.cell().orElseThrow();
        SwapKind kind = kindOf(input).orElse(SwapKind.GIVE);
        SwapCandidates found;
        try {
            found = requests.candidates(
                    context.principal().userId(), seat.roster().id(), date, cell.shiftId(), kind);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        Map<UUID, String> names = desk.shownNames(
                context.principal().userId(),
                false,
                found.candidates().stream().map(SwapCandidate::userId).toList());
        Roster roster = seat.roster();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("my_shift", RosterDesk.dayLabel(date) + " " + RosterDesk.cellLabel(roster.rules(), cell));
        fields.put("kind", RosterDesk.swapKindLabel(kind));
        fields.put("can_change_until", RosterDesk.when(found.deadline(), desk.zoneOf(context)));
        fields.put(
                "can_pick",
                found.candidates().stream()
                        .filter(SwapCandidate::selectable)
                        .map(candidate -> lineOf(roster, candidate, found.accounts(), names))
                        .toList());
        fields.put(
                "cannot_pick",
                found.candidates().stream()
                        .filter(candidate -> !candidate.selectable())
                        .map(candidate -> lineOf(roster, candidate, found.accounts(), names))
                        .toList());
        if (found.ownerAlertedAt() != null) {
            fields.put("leader_already_told", true);
        }
        // 보기만으로 끝나지 않게 다음 길을 싣는다(실측 10-31 "대신해 줄 사람 있을까": 후보를 읽고 멈췄다) — 누구에게든 묻는 카드는 후보 없이 바로 만든다.
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put(
                "next",
                "to ask everyone who can take it (대신할 사람 찾기): propose_roster_swap kind OPEN_CALL date " + date
                        + "; to one person: propose_roster_swap with name");
        return new ToolOutput(List.of(desk.entityOf(seat, fields)), notes);
    }

    private Map<String, Object> lineOf(
            Roster roster, SwapCandidate candidate, MemberAccounts accounts, Map<UUID, String> names) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("name", names.getOrDefault(candidate.userId(), RosterDesk.HIDDEN_NAME));
        if (candidate.to() != null) {
            line.put(
                    "their_shift",
                    RosterDesk.dayLabel(candidate.to().date()) + " "
                            + RosterDesk.cellLabel(roster.rules(), candidate.to()));
        }
        if (candidate.reason() != null) {
            line.put("why_not", candidate.reason().name());
        }
        if (!candidate.violations().isEmpty()) {
            line.put(
                    "broken_rules",
                    candidate.violations().stream()
                            .map(violation -> desk.violation(violation, accounts, names))
                            .toList());
        }
        if (candidate.load() != null) {
            line.put("work_days_after", candidate.load().workDays());
            line.put("consecutive_days_after", candidate.load().consecutiveDays());
        }
        return line;
    }

    static Optional<SwapKind> kindOf(ToolInput input) {
        Optional<String> said = input.text("kind").filter(text -> !text.isBlank());
        if (said.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(SwapKind.valueOf(said.get().strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            throw ToolRejectedException.invalidInput("kind is SWAP, GIVE or OPEN_CALL");
        }
    }

    /** 내 그날 근무 하나 — 없으면 막고, 둘이면 고르기 카드. */
    record Mine(Optional<RosterAssignment> cell, Optional<ToolOutput> stop) {}

    static Mine myShift(
            RosterDesk desk,
            ViewPublishedRoster published,
            ToolContext context,
            RosterDesk.Seat seat,
            LocalDate date,
            Optional<String> shiftSaid) {
        Roster roster = seat.roster();
        List<RosterAssignment> mine;
        try {
            mine = published.mine(context.principal().userId(), roster.id()).cells().stream()
                    .filter(cell -> cell.date().equals(date))
                    .toList();
        } catch (DomainException refused) {
            return new Mine(Optional.empty(), Optional.of(RosterDesk.refusal(refused)));
        }
        Optional<String> said = shiftSaid.filter(text -> !text.isBlank());
        if (said.isPresent()) {
            List<String> wanted = RosterDesk.shifts(roster.rules(), said.get()).stream()
                    .map(ShiftType::id)
                    .toList();
            mine = mine.stream().filter(cell -> wanted.contains(cell.shiftId())).toList();
        }
        if (mine.isEmpty()) {
            return new Mine(
                    Optional.empty(),
                    Optional.of(RosterDesk.refusal("NO_SHIFT_THAT_DAY", RosterDesk.dayLabel(date) + "에는 근무가 없어요.")));
        }
        if (mine.size() > 1) {
            return new Mine(
                    Optional.empty(),
                    Optional.of(desk.choose(
                            context,
                            "어느 근무예요?",
                            mine.stream()
                                    .map(cell -> {
                                        String label = RosterDesk.dayLabel(date) + " "
                                                + RosterDesk.cellLabel(roster.rules(), cell);
                                        return new RosterDesk.Choice(label, label + " 근무요");
                                    })
                                    .toList())));
        }
        return new Mine(Optional.of(mine.getFirst()), Optional.empty());
    }
}
