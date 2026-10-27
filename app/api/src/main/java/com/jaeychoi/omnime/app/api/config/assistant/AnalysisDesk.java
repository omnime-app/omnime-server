package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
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
 * <p>한 번의 분석이 내미는 제안 수는 분석 길과 같은 상한({@code interpretation.max-events})이다. 지시문이 아니라 여기서 센다.
 */
@RequiredArgsConstructor
public final class AnalysisDesk {
    private final InterpretationJobRepository jobs;
    private final AgentAnalysis analysis;
    private final int maxSuggestions;

    /** 모델이 낸 제안 하나({@code type}·{@code confidence}과 그 칸). 규칙에 걸려 남는 것이 없으면 까닭을 덧말로 돌려준다. */
    ToolOutput suggest(ToolContext context, ObjectNode suggestion) {
        Optional<InterpretationJob> job = context.requestId()
                .flatMap(id -> jobs.findByIdAndUserId(id, context.principal().userId()))
                .filter(found -> found.purpose() == InterpretationPurpose.ANALYZE)
                .filter(found -> found.targetScheduleId() != null);
        if (job.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_AN_ANALYSIS");
        }
        if (context.trail().idsOf(AssistantKinds.PROPOSAL).size() >= maxSuggestions) {
            return ToolOutput.note("not_proposed", "SUGGESTION_LIMIT_REACHED");
        }
        UUID scheduleId = job.get().targetScheduleId();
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
        return ToolOutput.of(made.stream().map(ProposalDesk::entityOf).toList());
    }
}
