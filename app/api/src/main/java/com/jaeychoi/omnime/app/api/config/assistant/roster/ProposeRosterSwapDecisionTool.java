package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장의 근무 바꾸기 승인·거절(2-3절) — 앱의 승인 시트와 같은 {@link AnswerRosterSwap#approve}·{@link AnswerRosterSwap#reject}. 조건을 지키는지는
 * 이 코드가 지금 게시본으로 다시 센 결과로 가른다: "다 승인해 줘"는 <b>지키는 것만 한 카드로 묶고</b>([모두 승인]), 어기는 것은 하나씩 따로 묻는다([조건
 * 무시하고 승인], Q3). 하나짜리 카드는 [거절][승인] 둘 다 단다 — 누를 때 {@code {"decision": "APPROVE"|"REJECT"}}가 온다. 남에게 닿는 일이라 늘
 * 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterSwapDecisionTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_swap_decision";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_swap_decision",
            "For the group leader: approve or reject shift swaps waiting for approval. Give one swap (from"
                    + " list_roster_swap_approvals) or all. Approving all puts the ones that keep the rules on one card and"
                    + " each rule-breaking one on its own card.",
            List.of(
                    ToolParam.text("decision", "APPROVE or REJECT"),
                    ToolParam.optionalRef("swap", AssistantKinds.ROSTER_SWAP, "one swap"),
                    ToolParam.flag("all", "true for every swap waiting on this roster"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "근무 바꾸기 승인 준비 중");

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
        String decision = decisionOf(input.requireText("decision"));
        UUID me = context.principal().userId();
        Optional<UUID> one = input.optionalRef("swap");
        boolean all = input.bool("all").orElse(false);
        if (one.isPresent() == all) {
            throw ToolRejectedException.invalidInput("give one swap or all");
        }
        List<SwapView> picked;
        RosterDesk.Seat seat;
        try {
            if (one.isPresent()) {
                SwapView view = swaps.get(me, one.get());
                if (!view.viewerIsOwner()) {
                    return RosterDesk.refusal(RosterDesk.NOT_OWNER, RosterDesk.NOT_OWNER_MESSAGE);
                }
                if (view.swap().status() != SwapStatus.PENDING_APPROVAL) {
                    return RosterDesk.refusal("NOT_WAITING_FOR_APPROVAL", "승인을 기다리는 근무 바꾸기가 아니에요.");
                }
                Optional<RosterDesk.Seat> found = desk.all(context, input, RosterDesk.Need.OWNER).stream()
                        .filter(candidate ->
                                candidate.roster().id().equals(view.roster().id()))
                        .findFirst();
                if (found.isEmpty()) {
                    return RosterDesk.refusal(RosterDesk.NOT_OWNER, RosterDesk.NOT_OWNER_MESSAGE);
                }
                seat = found.get();
                picked = List.of(view);
            } else {
                RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
                if (lookup instanceof RosterDesk.Stop stop) {
                    return stop.output();
                }
                seat = ((RosterDesk.Found) lookup).seat();
                picked = swaps.list(me, seat.roster().id(), Set.of(SwapStatus.PENDING_APPROVAL));
            }
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        if (picked.isEmpty()) {
            return RosterDesk.refusal("NOTHING_TO_APPROVE", "승인을 기다리는 근무 바꾸기가 없어요.");
        }
        Map<UUID, String> people = desk.memberNames(picked.stream()
                .flatMap(view -> RosterDesk.peopleOf(view).stream())
                .distinct()
                .toList());
        List<ToolEntity> cards = new ArrayList<>();
        if (decision.equals("REJECT") || picked.size() == 1) {
            boolean breaks = picked.size() == 1 && breaks(picked.getFirst());
            cards.addAll(offer(context, seat, picked, decision, breaks, people).entities());
        } else {
            List<SwapView> keeping =
                    picked.stream().filter(view -> !breaks(view)).toList();
            if (!keeping.isEmpty()) {
                cards.addAll(
                        offer(context, seat, keeping, decision, false, people).entities());
            }
            for (SwapView breaking : picked.stream()
                    .filter(ProposeRosterSwapDecisionTool::breaks)
                    .toList()) {
                cards.addAll(offer(context, seat, List.of(breaking), decision, true, people)
                        .entities());
            }
        }
        return ToolOutput.of(cards);
    }

    /** 승인 대기 목록에 없거나 다시 셀 수 없으면(게시본과 더는 맞지 않다) 어기는 것으로 보지 않는다 — 누르면 유스케이스가 STALE로 닫는다. */
    private static boolean breaks(SwapView view) {
        return view.check() != null && !view.check().violations().isEmpty();
    }

    private ToolOutput offer(
            ToolContext context,
            RosterDesk.Seat seat,
            List<SwapView> views,
            String decision,
            boolean forced,
            Map<UUID, String> people) {
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", seat.roster().id().toString())
                .put("decision", decision)
                .put("forced", forced);
        ArrayNode ids = payload.putArray("swaps");
        views.forEach(view -> ids.add(view.swap().id().toString()));
        ObjectNode shown = desk.shown(payload, seat)
                .put("decision", decision)
                .put("forced", forced)
                .put("single", views.size() == 1);
        ArrayNode items = shown.putArray("items");
        for (SwapView view : views) {
            ObjectNode item = items.addObject()
                    .put("swapId", view.swap().id().toString())
                    .put("kind", view.swap().kind().name())
                    .put("requesterName", people.getOrDefault(view.swap().requesterId(), ""))
                    .put(
                            "targetName",
                            view.swap().targetId() == null
                                    ? null
                                    : people.getOrDefault(view.swap().targetId(), ""))
                    .put("keepsRules", !breaks(view));
            ArrayNode cells = item.putArray("cells");
            view.swap().cells().forEach(cell -> cells.addObject()
                    .put("side", cell.side().name())
                    .put("userId", String.valueOf(view.swap().ownerOf(cell)))
                    .put("name", people.getOrDefault(view.swap().ownerOf(cell), ""))
                    .put("date", cell.date().toString())
                    .put(
                            "label",
                            RosterDesk.dayLabel(cell.date()) + " "
                                    + RosterDesk.cellLabel(view.roster().rules(), cell.shiftId(), cell.positionId())));
            item.set(
                    "violations",
                    desk.violationsJson(
                            view.check() == null ? List.of() : view.check().violations(),
                            view.check() == null
                                    ? MemberAccounts.NONE
                                    : view.check().accounts(),
                            people));
        }
        shown.set(
                "open",
                views.size() == 1
                        ? desk.screen("roster_swap_detail", seat.roster())
                                .put("swapId", views.getFirst().swap().id().toString())
                        : desk.screen("roster_swap_approvals", seat.roster()));
        shown.putNull("edit");
        String what = views.size() == 1
                ? people.getOrDefault(views.getFirst().swap().requesterId(), "") + "님의 근무 바꾸기를 "
                : "근무 바꾸기 " + views.size() + "개를 ";
        String verb = decision.equals("REJECT") ? "거절해요" : forced ? "조건 무시하고 승인해요" : "승인해요";
        return desk.offer(context, KIND, payload, what + verb);
    }

    private static String decisionOf(String said) {
        String decision = said.strip().toUpperCase(Locale.ROOT);
        if (!decision.equals("APPROVE") && !decision.equals("REJECT")) {
            throw ToolRejectedException.invalidInput("decision is APPROVE or REJECT");
        }
        return decision;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        Set<String> ids = new TreeSet<>();
        payload.path("swaps").forEach(id -> ids.add(id.asText()));
        return Optional.of("swaps=" + String.join(",", ids));
    }

    /**
     * 확인한 모임장으로 하나씩 승인·거절한다. 하나짜리 카드는 누른 버튼({@code decision})을 따른다. 하나가 막혀도 나머지는 하고, 막힌 것을 결과에 싣는다 —
     * 하나도 하지 못했으면 그 까닭을 그대로 던진다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        String decision = payload.path("decision").asText();
        if (payload.path("swaps").size() == 1 && input.has("decision")) {
            decision = decisionOf(input.path("decision").asText());
        }
        boolean forced = payload.path("forced").asBoolean(false);
        ObjectNode result = desk.json().createObjectNode().put("decision", decision);
        ArrayNode done = result.putArray("done");
        ArrayNode failed = result.putArray("failed");
        DomainException first = null;
        for (JsonNode id : payload.path("swaps")) {
            UUID swapId = UUID.fromString(id.asText());
            try {
                if (decision.equals("REJECT")) {
                    answer.reject(userId, swapId);
                } else {
                    answer.approve(userId, swapId, forced);
                }
                done.add(swapId.toString());
            } catch (DomainException refused) {
                first = first == null ? refused : first;
                failed.addObject()
                        .put("swapId", swapId.toString())
                        .put(
                                "message",
                                String.valueOf(
                                        RosterDesk.refusal(refused).notes().get("message")));
            }
        }
        if (done.isEmpty() && first != null) {
            throw first;
        }
        return Optional.of(result);
    }
}
