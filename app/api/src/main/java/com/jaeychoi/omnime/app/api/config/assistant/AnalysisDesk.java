package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AgentAnalysis;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 분석 도구들이 함께 쓰는 창구. <b>무엇을 분석하는지는 모델이 정하지 않는다</b> — 이 실행의 요청(작업 행)이 든 일정이고, 작업 행은 이
 * 사람의 것이며 분석 요청이어야 한다. 그래서 분석 도구에는 일정 칸이 없다.
 *
 * <p>한 번의 분석이 내미는 제안 수는 모든 에이전트와 같은 상한({@code interpretation.max-events})이고 관문이 센다
 * ({@link com.jaeychoi.omnime.domain.assistant.tool.ToolGate}).
 */
@RequiredArgsConstructor
public final class AnalysisDesk {
    private final InterpretationJobRepository jobs;
    private final AgentAnalysis analysis;
    private final RosterShiftWrites shifts;
    private final UserTimezoneResolver timezones;

    /** 모델이 낸 제안 하나({@code type}·{@code confidence}과 그 칸). 규칙에 걸려 남는 것이 없으면 까닭을 덧말로 돌려준다. */
    ToolOutput suggest(ToolContext context, ObjectNode suggestion) {
        Optional<InterpretationJob> job = context.requestId()
                .flatMap(id -> jobs.findByIdAndUserId(id, context.principal().userId()))
                .filter(found -> found.purpose() == InterpretationPurpose.ANALYZE)
                .filter(found -> found.targetScheduleId() != null);
        if (job.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_AN_ANALYSIS");
        }
        UUID scheduleId = job.get().targetScheduleId();
        // 분석한 일정을 고치는 제안(EDIT·STEPS·COURSE)은 근무면 내지 않는다 — 새 일정 제안(NEW)은 근무를 건드리지 않는다.
        if (!"NEW".equals(suggestion.path("type").asText())) {
            Optional<ToolOutput> shift = shifts.refusedIfShift(context, scheduleId);
            if (shift.isPresent()) {
                return shift.get();
            }
        }
        String notes = job.get().messages().isEmpty()
                ? null
                : job.get().messages().getFirst().text();
        List<ScheduleProposal> made;
        try {
            made = analysis.suggest(
                    context.principal().userId(),
                    scheduleId,
                    notes,
                    suggestion,
                    "agent:" + context.agentKey(),
                    "agent");
        } catch (NoScheduleFoundException nothing) {
            return ToolOutput.note("not_proposed", nothing.reason().name());
        }
        made.forEach(proposal -> context.trail().produced(AssistantKinds.PROPOSAL, proposal.id()));
        java.time.ZoneId zone = timezones.timezoneOf(context.principal().userId());
        return ToolOutput.of(made.stream()
                .map(proposal -> ProposalDesk.entityOf(proposal, zone))
                .toList());
    }
}
