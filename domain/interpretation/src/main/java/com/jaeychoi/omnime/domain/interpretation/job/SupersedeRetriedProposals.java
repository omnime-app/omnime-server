package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * 재시도가 <b>실제로 결과를 낸 뒤에</b> 원본이 남긴 확인 대기 제안을 거둔다.
 *
 * <p>다시 물어본 것이니 옛 답은 버린다 — 그러지 않으면 재시도가 낳은 제안과 옛 제안이 인박스에 함께
 * 쌓여 같은 일정이 두 번 보인다.
 *
 * <p><b>제출 시점이 아니라 성공 시점인 것이 핵심이다.</b> 보내는 순간 거두면 재시도가 빈손으로 끝났을
 * 때 원본도 새 제안도 없는 막다른 길이 남는다. 사용자는 아무것도 얻지 못한 채 다시 시도할 길만 잃는다.
 */
@RequiredArgsConstructor
public class SupersedeRetriedProposals {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    /** 이미 수락한 것은 건드리지 않는다 — 사용자가 일정으로 만든 것을 다시 물어본다고 없앨 수는 없다. */
    public void supersede(InterpretationJob succeededRetry) {
        if (succeededRetry.retriedFromJobId() == null) {
            return;
        }
        jobs.findByIdAndUserId(succeededRetry.retriedFromJobId(), succeededRetry.userId())
                .map(InterpretationJob::interpretationId)
                .ifPresent(originalInterpretationId ->
                        proposals.findGroupMembers(succeededRetry.userId(), List.of(originalInterpretationId)).stream()
                                .filter(proposal -> proposal.status() == ProposalStatus.PENDING)
                                .forEach(proposal -> proposals.save(proposal.rejected())));
    }
}
