package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 재시도가 결과를 낸 뒤에만 원본의 옛 답을 거둔다.
 *
 * <p>제출 시점에 거두면 재시도가 빈손으로 끝났을 때 원본도 새 제안도 없는 막다른 길이 남는다.
 * 사용자는 아무것도 얻지 못한 채 다시 시도할 길만 잃는다 — 실제로 그렇게 막혔다.
 */
class SupersedeRetriedProposalsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-01T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final SupersedeRetriedProposals supersede = new SupersedeRetriedProposals(jobs, proposals);

    @Test
    void 재시도가_결과를_내면_원본의_확인_대기_제안을_거둔다() {
        ScheduleProposal pending = proposals.save(pendingProposal());
        ScheduleProposal accepted = proposals.save(pendingProposal().accepted());
        InterpretationJob original = finishedOriginal(pending.id());
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(original, "원문 치과요", NOW));

        supersede.supersede(retry);

        assertThat(status(pending)).isEqualTo(ProposalStatus.REJECTED);
        assertThat(status(accepted)).as("이미 일정이 된 것을 다시 물어본다고 없앨 수는 없다").isEqualTo(ProposalStatus.ACCEPTED);
    }

    @Test
    void 재시도가_아닌_잡은_아무것도_거두지_않는다() {
        ScheduleProposal pending = proposals.save(pendingProposal());
        InterpretationJob plain = finishedOriginal(pending.id());

        supersede.supersede(plain);

        assertThat(status(pending)).isEqualTo(ProposalStatus.PENDING);
    }

    private ProposalStatus status(ScheduleProposal proposal) {
        return proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow().status();
    }

    private InterpretationJob finishedOriginal(UUID interpretationId) {
        InterpretationJob original = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "원문", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(original.id(), NOW);
        jobs.finishDone(original.id(), interpretationId, NOW);
        return jobs.findById(original.id()).orElseThrow();
    }

    private static ScheduleProposal pendingProposal() {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "원문",
                List.of(),
                new ScheduleDraft(
                        "회의",
                        OffsetDateTime.parse("2026-09-01T09:00:00Z"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }
}
