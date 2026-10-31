package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidates;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장에게 알리기(근무 바꾸기 설계 5절, 화면 2-2 ①) — 대신할 사람이 없을 때 요청한 사람이 모임장에게 한 번 알린다. 둘이다: 물을 사람이 0명이라
 * 요청을 만들 수 없는 근무({@link RequestRosterSwap#alertOwner}), 아무도 맡지 않고 닫힌 대신할 사람 찾기({@link AnswerRosterSwap#alertOwner}).
 * 0명인지·이미 알렸는지·모임장 자신의 근무인지는 이 코드가 미리 보고 누를 때 유스케이스가 잠근 근무표로 다시 본다. 모임장에게 닿는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterOwnerAlertTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_owner_alert";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_owner_alert",
            "Tell the group leader that nobody can take the user's shift: either a shift nobody can be asked about"
                    + " (date), or a 'find someone' request that nobody took (swap).",
            List.of(
                    ToolParam.optionalText("date", "the day of the user's shift, " + RosterDesk.DAY_FORMAT),
                    ToolParam.optionalText("shift", "the user's shift name that day, when they work twice"),
                    ToolParam.optionalRef("swap", AssistantKinds.ROSTER_SWAP, "the closed request nobody took"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "모임장에게 알리기 준비 중");

    private final RosterDesk desk;
    private final ViewPublishedRoster published;
    private final RequestRosterSwap requests;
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
        UUID me = context.principal().userId();
        Optional<UUID> swapRef = input.optionalRef("swap");
        if (swapRef.isPresent()) {
            SwapView view;
            try {
                view = swaps.get(me, swapRef.get());
            } catch (DomainException refused) {
                return RosterDesk.refusal(refused);
            }
            boolean nobodyTook = view.swap().awaitingTaker()
                    && (view.swap().status() == SwapStatus.DECLINED
                            || view.swap().status() == SwapStatus.EXPIRED);
            if (!me.equals(view.swap().requesterId()) || !nobodyTook) {
                return RosterDesk.refusal("ROSTER_SWAP_NOT_ALLOWED", "이미 답했거나 닫힌 근무 바꾸기예요.");
            }
            if (view.swap().ownerAlertedAt() != null) {
                return RosterDesk.refusal("LEADER_ALREADY_TOLD", "이미 모임장에게 알렸어요.");
            }
            ObjectNode payload =
                    desk.json().createObjectNode().put("swap", view.swap().id().toString());
            ObjectNode shown = payload.putObject("shown")
                    .put("rosterId", view.roster().id().toString())
                    .put("teamId", view.roster().teamId().toString())
                    .put("rosterTitle", view.roster().title())
                    .put("swapId", view.swap().id().toString())
                    .put(
                            "label",
                            RosterDesk.dayLabel(view.swap().fromCell().date()) + " "
                                    + RosterDesk.cellLabel(
                                            view.roster().rules(),
                                            view.swap().fromCell().shiftId(),
                                            view.swap().fromCell().positionId()));
            shown.set(
                    "open",
                    desk.screen("roster_swap_detail", view.roster())
                            .put("swapId", view.swap().id().toString()));
            shown.putNull("edit");
            return desk.offer(context, KIND, payload, shown.path("label").asText() + " 대신할 사람이 없다고 모임장에게 알려요");
        }
        LocalDate date = desk.optionalDay(context, input, "date")
                .orElseThrow(() -> ToolRejectedException.invalidInput("give date or swap"));
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.WORKING_PUBLISHED, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        if (seat.owner()) {
            return RosterDesk.refusal("ROSTER_SWAP_OWNER_EDITS", "모임장은 근무표 편집에서 바로 바꿀 수 있어요.");
        }
        ListSwapCandidatesTool.Mine mine =
                ListSwapCandidatesTool.myShift(desk, published, context, seat, date, input.text("shift"));
        if (mine.stop().isPresent()) {
            return mine.stop().get();
        }
        RosterAssignment cell = mine.cell().orElseThrow();
        SwapCandidates found;
        try {
            found = requests.candidates(me, seat.roster().id(), date, cell.shiftId(), SwapKind.OPEN_CALL);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        if (found.candidates().stream().anyMatch(SwapCandidate::selectable)) {
            return RosterDesk.refusal("ROSTER_SWAP_HAS_CANDIDATES", "맡을 수 있는 사람이 있어요. 대신할 사람 찾기로 물어봐 주세요.");
        }
        if (found.ownerAlertedAt() != null) {
            return RosterDesk.refusal("LEADER_ALREADY_TOLD", "이미 모임장에게 알렸어요.");
        }
        return offerForShift(desk, context, seat, cell);
    }

    /** 물을 사람이 0명인 내 근무의 알리기 카드 — 대신할 사람 찾기 카드가 0명일 때도 이것을 낸다. */
    static ToolOutput offerForShift(RosterDesk desk, ToolContext context, RosterDesk.Seat seat, RosterAssignment cell) {
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", seat.roster().id().toString())
                .put("date", cell.date().toString())
                .put("shiftId", cell.shiftId());
        String label = RosterDesk.dayLabel(cell.date()) + " "
                + RosterDesk.cellLabel(seat.roster().rules(), cell);
        ObjectNode shown = desk.shown(payload, seat)
                .put("date", cell.date().toString())
                .put("shiftId", cell.shiftId())
                .put("label", label)
                .put("candidates", 0);
        shown.set(
                "open",
                desk.screen("roster_swap_compose", seat.roster())
                        .put("kind", SwapKind.OPEN_CALL.name())
                        .put("date", cell.date().toString())
                        .put("shiftId", cell.shiftId()));
        shown.putNull("edit");
        return desk.offer(context, KIND, payload, label + " 대신할 사람이 없다고 모임장에게 알려요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return payload.hasNonNull("swap")
                ? Optional.of("swap=" + payload.path("swap").asText())
                : Optional.of("roster=" + payload.path("roster").asText() + ";date="
                        + payload.path("date").asText() + ";shift="
                        + payload.path("shiftId").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        if (payload.hasNonNull("swap")) {
            answer.alertOwner(userId, UUID.fromString(payload.path("swap").asText()));
            return Optional.of(desk.json().createObjectNode().put("alerted", true));
        }
        RequestRosterSwap.ShiftOwnerAlert alert = requests.alertOwner(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                LocalDate.parse(payload.path("date").asText()),
                payload.path("shiftId").asText());
        return Optional.of(
                desk.json().createObjectNode().put("alerted", true).put("alreadyAlerted", alert.alreadyAlerted()));
    }
}
