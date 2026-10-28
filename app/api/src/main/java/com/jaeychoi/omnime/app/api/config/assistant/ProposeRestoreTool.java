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
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 지운 일정 되살리기 카드. 둘 중 하나를 받는다.
 *
 * <ul>
 *   <li>반영된 취소 제안("아까 취소한 거 되돌려 줘") — 앱의 [되돌리기]와 같은 {@link UndoScheduleProposal}이고 기한도 그것이 본다
 *   <li>지운 일정({@code list_deleted_schedules}의 참조, "어제 취소한 그 일정 다시 잡혔어") — 지움 표시를 지워 같은 일정으로
 *       되살린다({@link RestoreSchedule}). 기한 없이 되지만 찾는 도구가 최근 30일만 보인다
 * </ul>
 *
 * <p>새로 넣은 일정을 되돌리는 것은 취소 제안, 바꾼 것을 되돌리는 것은 바꾸기 제안이다(지시문).
 */
@RequiredArgsConstructor
public final class ProposeRestoreTool implements AgentTool, ActionHandler {
    static final String KIND = "restore_cancelled";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_restore",
            "Propose bringing back a deleted schedule: give either an applied cancel card (proposal) or a deleted"
                    + " schedule from list_deleted_schedules (schedule). The user confirms it on a card.",
            List.of(
                    ToolParam.optionalRef("proposal", AssistantKinds.PROPOSAL, "the applied cancel card"),
                    ToolParam.optionalRef(
                            "schedule", AssistantKinds.DELETED_SCHEDULE, "a deleted schedule to bring back")),
            "되살리기 준비 중");

    private final Supplier<PendingActions> actions;
    private final ScheduleProposalRepository proposals;
    private final UndoScheduleProposal undoScheduleProposal;
    private final DeletedSchedules deletedSchedules;
    private final RestoreSchedule restoreSchedule;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<UUID> proposal = input.optionalRef("proposal");
        Optional<UUID> schedule = input.optionalRef("schedule");
        if (proposal.isPresent() == schedule.isPresent()) {
            throw ToolRejectedException.invalidInput("give either proposal or schedule");
        }
        return proposal.isPresent() ? offerUndo(proposal.get(), context) : offerRestore(schedule.get(), context);
    }

    private ToolOutput offerUndo(UUID proposalId, ToolContext context) {
        Optional<ScheduleProposal> found =
                proposals.findByIdAndUserId(proposalId, context.principal().userId());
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
        return ActionCards.offer(actions.get(), context, KIND, payload, summaryOf(title));
    }

    /** 관문이 이미 "되살릴 수 있게 지운 내 일정"인지 보았다. 그사이 되살아났으면 카드를 만들지 않는다. */
    private ToolOutput offerRestore(UUID scheduleId, ToolContext context) {
        Optional<DeletedSchedule> found =
                deletedSchedules.find(context.principal().userId(), scheduleId);
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_DELETED");
        }
        if (found.get().teamUnavailable()) {
            // 모임이 끝났거나 주인이 모임을 나갔다 — 되살리면 끝난 모임의 일정이나 멤버가 아닌 사람의 모임 일정이 된다.
            return ToolOutput.note("not_proposed", "TEAM_SCHEDULE_NOT_RESTORABLE");
        }
        String title = found.get().title() == null ? "" : found.get().title();
        ObjectNode payload = json.createObjectNode().put("schedule", scheduleId.toString());
        payload.putObject("shown").put("scheduleId", scheduleId.toString()).put("title", title);
        return ActionCards.offer(actions.get(), context, KIND, payload, summaryOf(title));
    }

    private static String summaryOf(String title) {
        return title.isBlank() ? "지운 일정을 되살려요" : "지운 ‘" + ActionCards.clipped(title) + "’ 일정을 되살려요";
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        List<UUID> restored = payload.hasNonNull("schedule")
                ? List.of(restoreSchedule.restore(
                        userId, UUID.fromString(payload.path("schedule").asText())))
                : undoScheduleProposal.undo(
                        userId, UUID.fromString(payload.path("proposal").asText()));
        ObjectNode result = json.createObjectNode();
        var ids = result.putArray("scheduleIds");
        restored.forEach(id -> ids.add(id.toString()));
        return Optional.of(result);
    }
}
