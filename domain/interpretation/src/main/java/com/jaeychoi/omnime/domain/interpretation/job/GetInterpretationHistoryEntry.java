package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * 기록 한 줄을 <b>id 하나로</b> 가져온다.
 *
 * <p><b>목록 없이 상세를 여는 길이다.</b> 기록 목록에서 줄을 눌러 들어가는 것 말고도, 제안 카드처럼
 * 요청 id만 들고 있는 자리에서 같은 화면을 열 수 있어야 한다. 목록이 나르던 값을 물려받는 구조로
 * 두면 그런 자리에서는 출처도 시각도 빈 채로 뜬다.
 *
 * <p>{@link ListInterpretationHistory}와 세는 방법이 같다 — 제안 개수는 잡이 가리키는 첫 건에서
 * <b>묶음 전체로 넓혀</b> 세고, 재시도 여부는 요청당 한 번이라는 규칙을 서버가 판정한다. 두 곳이
 * 다르게 세면 목록의 "3건"과 상세의 "1건"이 어긋난다.
 */
@RequiredArgsConstructor
public class GetInterpretationHistoryEntry {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    /** 남의 잡이면 존재하지 않는 것과 같게 다룬다. */
    public InterpretationHistoryEntry get(UUID userId, UUID jobId) {
        InterpretationJob job =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        return new InterpretationHistoryEntry(job, scheduleCountOf(userId, job), alreadyRetried(userId, jobId));
    }

    private long scheduleCountOf(UUID userId, InterpretationJob job) {
        UUID firstProposalId = job.interpretationId();
        if (firstProposalId == null) {
            return 0L;
        }
        Map<UUID, Long> byProposal = proposals.countGroupMembers(userId, List.of(firstProposalId));
        return byProposal.getOrDefault(firstProposalId, 0L);
    }

    private boolean alreadyRetried(UUID userId, UUID jobId) {
        Set<UUID> retried = jobs.findAlreadyRetried(userId, List.of(jobId));
        return retried.contains(jobId);
    }
}
