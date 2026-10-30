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
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;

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
 *
 * <p>자동 모드에서 확신이 하한을 넘으면 카드 없이 바로 되살린다({@link AutoApply}). 모임 일정·함께하던 사람이 있는 일정은 언제나
 * 카드다 — 다른 사람의 달력에도 다시 나타난다. 지운 일정을 되살린 것은 앱의 삭제와 같은
 * {@link DeleteOrLeaveSchedule}로 다시 지워 되돌린다. 취소 제안을 되돌린 것은 되돌리기가 없다 — 그 제안은 이미 되돌린 상태라 다시
 * 지우면 제안과 일정이 어긋난다.
 */
@RequiredArgsConstructor
public final class ProposeRestoreTool implements AgentTool, ActionHandler {
    static final String KIND = "restore_cancelled";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_restore",
            "Bring back a deleted schedule: give either an applied cancel card (proposal) or a deleted schedule from"
                    + " list_deleted_schedules (schedule). Applied right away when the user's settings allow it;"
                    + " otherwise the user confirms it on a card.",
            List.of(
                    ToolParam.optionalRef("proposal", AssistantKinds.PROPOSAL, "the applied cancel card"),
                    ToolParam.optionalRef(
                            "schedule", AssistantKinds.DELETED_SCHEDULE, "a deleted schedule to bring back"),
                    AutoApply.CONFIDENCE),
            "되살리기 준비 중");

    private final Supplier<PendingActions> actions;
    private final ScheduleProposalRepository proposals;
    private final UndoScheduleProposal undoScheduleProposal;
    private final DeletedSchedules deletedSchedules;
    private final RestoreSchedule restoreSchedule;
    private final DeleteOrLeaveSchedule deleteOrLeaveSchedule;
    private final ObjectMapper json;
    private final AutoApply autoApply;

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
        Optional<Double> confidence = AutoApply.confidenceOf(input);
        return proposal.isPresent()
                ? offerUndo(proposal.get(), context, confidence)
                : offerRestore(schedule.get(), context, confidence);
    }

    private ToolOutput offerUndo(UUID proposalId, ToolContext context, Optional<Double> confidence) {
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
        // 지운 일정을 여는 화면이 앱에 없다(기획 Q2①) — 본문 누르기도 [수정하기]도 없다. 되살린 뒤 [일정 보기]만이다.
        ActionCards.entry(
                payload.putObject("shown")
                        .put("proposalId", cancel.id().toString())
                        .put("title", title),
                null,
                null);
        boolean reachesOthers = cancel.targetScheduleIds().stream()
                .map(id -> deletedSchedules.find(context.principal().userId(), id))
                .anyMatch(deleted -> deleted.map(DeletedSchedule::reachesOthers).orElse(false));
        return offer(context, payload, title, confidence, reachesOthers);
    }

    /** 관문이 이미 "되살릴 수 있게 지운 내 일정"인지 보았다. 그사이 되살아났으면 카드를 만들지 않는다. */
    private ToolOutput offerRestore(UUID scheduleId, ToolContext context, Optional<Double> confidence) {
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
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", scheduleId.toString())
                        .put("title", title),
                null,
                null);
        return offer(context, payload, title, confidence, found.get().reachesOthers());
    }

    /**
     * 모임 일정이나 함께하던 사람이 있는 일정은 확신과 상관없이 카드다 — 되살리면 멤버 모두의 달력에 다시 나타나고, 그 되돌리기(다시 지우기)는
     * 멤버에게 "일정이 삭제됐어요"를 보낸다. 바로 하는 것은 나에게만 닿는 일이다(기획 2026-10-29).
     */
    private ToolOutput offer(
            ToolContext context, ObjectNode payload, String title, Optional<Double> confidence, boolean reachesOthers) {
        if (reachesOthers) {
            return ActionCards.offer(actions.get(), context, KIND, payload, summaryOf(title));
        }
        return autoApply.offer(
                actions.get(), context, KIND, payload, summaryOf(title), doneSummaryOf(title), confidence);
    }

    private static String summaryOf(String title) {
        return title.isBlank() ? "지운 일정을 되살려요" : "지운 ‘" + ActionCards.clipped(title) + "’ 일정을 되살려요";
    }

    private static String doneSummaryOf(String title) {
        return title.isBlank() ? "지운 일정을 되살렸어요" : "지운 ‘" + ActionCards.clipped(title) + "’ 일정을 되살렸어요";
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

    /** 지운 일정을 되살린 것만 되돌린다(다시 지운다). 취소 제안의 되돌리기는 되돌리기가 없다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        return payload.hasNonNull("schedule") ? Optional.of(json.createObjectNode()) : Optional.empty();
    }

    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        deleteOrLeaveSchedule.delete(
                userId, UUID.fromString(payload.path("schedule").asText()));
    }
}
