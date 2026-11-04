package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.MemberNames;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기에 답하기·취소하기(2-5절 "서연이랑 바꾸는 거 수락", "민지 근무 맡을게", "민지 요청 거절해 줘", "내 요청 취소해 줘") — 앱의 요청 화면과 같은
 * {@link AnswerRosterSwap}. 요청을 가리키지 않았으면 "나에게 온 근무 바꾸기"({@link ViewRosterSwaps#mine})에서 이름·날짜로 찾고, 여럿이면 고르기
 * 카드로 묻는다. 수락은 바꾼 뒤 조건을 어기면 막는다(멤버는 조건을 무시할 수 없다, Q3). 이미 누가 맡았으면 "다른 멤버가 맡았어요." 남에게 닿는 일이라 늘
 * 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterSwapAnswerTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_swap_answer";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_swap_answer",
            "Answer or cancel a shift swap: ACCEPT (also taking a 'find someone' request), DECLINE, or CANCEL the"
                    + " user's own request. Give the swap, or the other person's name and/or the day to find it among the"
                    + " user's open swaps.",
            List.of(
                    ToolParam.text("answer", "ACCEPT, DECLINE or CANCEL"),
                    ToolParam.optionalRef("swap", AssistantKinds.ROSTER_SWAP, "the swap, from list_my_roster_swaps"),
                    ToolParam.optionalText("name", "the other person in the swap"),
                    ToolParam.optionalText("date", "a day of a shift in the swap, " + RosterDesk.DAY_FORMAT),
                    RosterDesk.TEAM),
            "근무 바꾸기 답 준비 중");

    private final RosterDesk desk;
    private final ViewRosterSwaps swaps;
    private final AnswerRosterSwap answer;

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
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        String said = input.requireText("answer").strip().toUpperCase(Locale.ROOT);
        if (!List.of("ACCEPT", "DECLINE", "CANCEL").contains(said)) {
            throw ToolRejectedException.invalidInput("answer is ACCEPT, DECLINE or CANCEL");
        }
        UUID me = context.principal().userId();
        SwapView view;
        try {
            Optional<UUID> ref = input.optionalRef("swap");
            if (ref.isPresent()) {
                view = swaps.get(me, ref.get());
            } else {
                Picked picked = pick(context, input, said, me);
                if (picked.view() == null) {
                    return picked.stop();
                }
                view = picked.view();
            }
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        RosterSwap swap = view.swap();
        boolean owner = view.viewerIsOwner();
        Map<UUID, String> people = desk.shownNames(me, owner, RosterDesk.peopleOf(view));
        if (said.equals("CANCEL")) {
            boolean mayCancel = me.equals(swap.requesterId())
                    ? swap.status().open()
                    : me.equals(swap.targetId()) && swap.status() == SwapStatus.PENDING_APPROVAL;
            if (!mayCancel) {
                return RosterDesk.refusal("ROSTER_SWAP_NOT_ALLOWED", "이미 답했거나 닫힌 근무 바꾸기예요.");
            }
        } else if (!swap.awaitsAnswerFrom(me, view.invitees())) {
            return RosterDesk.refusal("ROSTER_SWAP_NOT_ALLOWED", "이미 답했거나 닫힌 근무 바꾸기예요.");
        }
        if (said.equals("ACCEPT")
                && view.check() != null
                && !view.check().violations().isEmpty()) {
            Map<String, Object> notes =
                    new LinkedHashMap<>(RosterDesk.refusal("ROSTER_SWAP_BREAKS_CONDITIONS", "바꾸면 근무 조건을 어겨요.")
                            .notes());
            notes.put(
                    "violations",
                    view.check().violations().stream()
                            .map(violation ->
                                    desk.violation(violation, view.check().accounts(), people))
                            .toList());
            return new ToolOutput(List.of(), notes);
        }
        ObjectNode payload =
                desk.json().createObjectNode().put("swap", swap.id().toString()).put("answer", said);
        ObjectNode shown = payload.putObject("shown")
                .put("rosterId", view.roster().id().toString())
                .put("teamId", view.roster().teamId().toString())
                .put("rosterTitle", view.roster().title())
                .put("swapId", swap.id().toString())
                .put("answer", said)
                .put("kind", swap.kind().name())
                .put("requesterName", people.getOrDefault(swap.requesterId(), RosterDesk.HIDDEN_NAME));
        if (swap.targetId() != null) {
            shown.put("targetName", people.getOrDefault(swap.targetId(), RosterDesk.HIDDEN_NAME));
        }
        var cells = shown.putArray("cells");
        swap.cells().forEach(cell -> cells.addObject()
                .put("side", cell.side().name())
                .put("name", people.getOrDefault(swap.ownerOf(cell), RosterDesk.HIDDEN_NAME))
                .put("date", cell.date().toString())
                .put(
                        "label",
                        RosterDesk.dayLabel(cell.date()) + " "
                                + RosterDesk.cellLabel(view.roster().rules(), cell.shiftId(), cell.positionId())));
        if (view.check() != null && said.equals("ACCEPT")) {
            boolean iRequested = me.equals(swap.requesterId());
            var load = iRequested ? view.check().requester() : view.check().target();
            if (load != null) {
                shown.putObject("myAfter")
                        .put("workDays", load.workDays())
                        .put("consecutiveDays", load.consecutiveDays())
                        .put("weekDays", load.weekDays());
            }
        }
        shown.set(
                "open",
                desk.screen("roster_swap_detail", view.roster())
                        .put("swapId", swap.id().toString()));
        shown.putNull("edit");
        String who = people.getOrDefault(swap.requesterId(), RosterDesk.HIDDEN_NAME);
        String summary =
                switch (said) {
                    case "ACCEPT" -> swap.awaitingTaker() ? who + "님 근무를 맡아요" : who + "님의 근무 바꾸기를 수락해요";
                    case "DECLINE" -> swap.awaitingTaker() ? who + "님 근무를 맡기 어렵다고 답해요" : who + "님의 근무 바꾸기를 거절해요";
                    default -> "근무 바꾸기 요청을 취소해요";
                };
        return desk.offer(context, KIND, payload, summary);
    }

    /** 찾은 요청이거나 멈춤(못 찾음·고르기 카드). */
    private record Picked(SwapView view, ToolOutput stop) {}

    /** 요청을 이름·날짜로 찾는다 — 하나면 그것, 여럿이면 고르기 카드, 없으면 "찾지 못했어요". */
    private Picked pick(ToolContext context, ToolInput input, String said, UUID me) {
        Optional<String> name = input.text("name").filter(text -> !text.isBlank());
        Optional<LocalDate> date = desk.optionalDay(context, input, "date");
        List<SwapView> open = new ArrayList<>();
        Map<UUID, String> people = new LinkedHashMap<>();
        for (RosterDesk.TeamLabel team : desk.teams(context, input)) {
            ViewRosterSwaps.Mine mine;
            try {
                mine = swaps.mine(me, team.id());
            } catch (DomainException hidden) {
                continue;
            }
            List<SwapView> here = said.equals("CANCEL") ? mine.sent() : mine.toAnswer();
            open.addAll(here);
            people.putAll(desk.shownNames(
                    me,
                    desk.isOwner(me, team.id()),
                    here.stream()
                            .flatMap(view -> RosterDesk.peopleOf(view).stream())
                            .distinct()
                            .toList()));
        }
        List<SwapView> found = open.stream()
                .filter(view -> date.isEmpty()
                        || view.swap().cells().stream()
                                .anyMatch(cell -> cell.date().equals(date.get())))
                .filter(view -> name.isEmpty() || mentions(view, name.get(), people, me))
                .toList();
        if (found.isEmpty()) {
            return new Picked(null, RosterDesk.refusal("NO_OPEN_SWAP", "답할 근무 바꾸기를 찾지 못했어요."));
        }
        if (found.size() == 1) {
            return new Picked(found.getFirst(), null);
        }
        return new Picked(
                null,
                desk.choose(
                        context,
                        "어느 근무 바꾸기예요?",
                        found.stream()
                                .limit(RosterDesk.MAX_CHOICES)
                                .map(view -> {
                                    String requester =
                                            people.getOrDefault(view.swap().requesterId(), RosterDesk.HIDDEN_NAME);
                                    String rest = RosterDesk.swapKindLabel(
                                                    view.swap().kind()) + " · "
                                            + RosterDesk.dayLabel(
                                                    view.swap().fromCell().date()) + " "
                                            + RosterDesk.cellLabel(
                                                    view.roster().rules(),
                                                    view.swap().fromCell().shiftId(),
                                                    view.swap().fromCell().positionId());
                                    return new RosterDesk.Choice(
                                            requester + " · " + rest,
                                            RosterDesk.quoted(requester) + "님의 " + rest + " 요청이요");
                                })
                                .toList()));
    }

    /** 그 이름이 요청의 상대(나 말고)인가. */
    private static boolean mentions(SwapView view, String said, Map<UUID, String> people, UUID me) {
        String wanted = MemberNames.normalized(said);
        return RosterDesk.peopleOf(view).stream()
                .filter(userId -> !userId.equals(me))
                .map(userId -> MemberNames.normalized(people.getOrDefault(userId, "")))
                .anyMatch(name -> !wanted.isEmpty() && name.contains(wanted));
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("swap=" + payload.path("swap").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID swapId = UUID.fromString(payload.path("swap").asText());
        RosterSwap after =
                switch (payload.path("answer").asText()) {
                    case "ACCEPT" -> answer.accept(userId, swapId);
                    case "DECLINE" -> answer.decline(userId, swapId);
                    default -> answer.cancel(userId, swapId);
                };
        return Optional.of(
                desk.json().createObjectNode().put("status", after.status().name()));
    }
}
