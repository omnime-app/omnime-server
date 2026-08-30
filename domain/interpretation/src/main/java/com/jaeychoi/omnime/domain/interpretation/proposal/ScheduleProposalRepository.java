package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleProposalRepository {

    ScheduleProposal save(ScheduleProposal proposal);

    /** 소유자까지 함께 확인한다. 다른 사용자의 제안이면 빈 값이다. */
    Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId);

    /** 해당 상태의 제안을 최신순으로 반환한다. */
    List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status);
}
