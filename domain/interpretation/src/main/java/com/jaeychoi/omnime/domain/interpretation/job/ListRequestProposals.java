package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * 요청 하나가 낳은 제안 전부. 기록에서 그 요청을 열었을 때만 부른다.
 *
 * <p>목록과 나눠 둔 이유는 무게다. 사용자가 열어 보지 않을 요청의 제안까지 목록이 통째로 나르면,
 * 상세로 나눈 의미가 없어지고 첫 응답만 무거워진다.
 *
 * <p>잡이 가리키는 첫 건에서 <b>묶음 전체로 넓힌다</b>. {@code interpretation_id}는 컬럼 하나라 한 건만
 * 가리키지만, 사진 한 장에서 다섯 건이 나온 요청에서 사용자가 본 것은 다섯 건이다.
 *
 * <p>아직 결과가 없는 요청은 빈 목록이다 — 없는 것이지 오류가 아니다.
 */
@RequiredArgsConstructor
public class ListRequestProposals {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    public List<ScheduleProposal> list(UUID userId, UUID jobId) {
        InterpretationJob job =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        if (job.interpretationId() == null) {
            return List.of();
        }
        return proposals.findGroupMembers(userId, List.of(job.interpretationId()));
    }
}
