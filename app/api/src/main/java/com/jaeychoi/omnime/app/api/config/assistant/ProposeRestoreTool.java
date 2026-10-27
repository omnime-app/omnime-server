package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * 지운 일정 되살리기 카드("아까 취소한 거 되돌려 줘"). 반영된 취소 제안만 되살린다 — 앱의 [되돌리기]와 같은 {@link UndoScheduleProposal}이고
 * 기한도 그것이 본다. 새로 넣은 일정을 되돌리는 것은 취소 제안, 바꾼 것을 되돌리는 것은 바꾸기 제안이다(지시문).
 */
@RequiredArgsConstructor
public final class ProposeRestoreTool implements AgentTool, ActionHandler {
    static final String KIND = "restore_cancelled";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_restore",
            "Propose bringing back schedules that an applied cancel card removed. The user confirms it on a card.",
            List.of(ToolParam.ref("proposal", AssistantKinds.PROPOSAL, "the applied cancel card")),
            "되살리기 준비 중");

    private final Supplier<PendingActions> actions;
    private final ScheduleProposalRepository proposals;
    private final UndoScheduleProposal undoScheduleProposal;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ScheduleProposal> found = proposals.findByIdAndUserId(
                input.ref("proposal"), context.principal().userId());
        if (found.isEmpty()
                || found.get().type() != ProposalType.CANCEL
                || found.get().status() != ProposalStatus.ACCEPTED) {
            return ToolOutput.note("not_proposed", "NOT_AN_APPLIED_CANCEL");
        }
        ScheduleProposal cancel = found.get();
        String title =
                cancel.proposedSchedule() == null || cancel.proposedSchedule().title() == null
                        ? ""
                        : cancel.proposedSchedule().title();
        ObjectNode payload = json.createObjectNode().put("proposal", cancel.id().toString());
        payload.putObject("shown").put("proposalId", cancel.id().toString()).put("title", title);
        String summary = title.isBlank() ? "지운 일정을 되살려요" : "지운 ‘" + ActionCards.clipped(title) + "’ 일정을 되살려요";
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        List<UUID> restored = undoScheduleProposal.undo(
                userId, UUID.fromString(payload.path("proposal").asText()));
        ObjectNode result = json.createObjectNode();
        var ids = result.putArray("scheduleIds");
        restored.forEach(id -> ids.add(id.toString()));
        return Optional.of(result);
    }
}
