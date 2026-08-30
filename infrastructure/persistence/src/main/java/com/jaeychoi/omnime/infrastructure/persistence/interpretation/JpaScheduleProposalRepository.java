package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleProposalRepository implements ScheduleProposalRepository {

    private final ScheduleProposalJpaRepository proposals;

    @Override
    public ScheduleProposal save(ScheduleProposal proposal) {
        return proposals.saveAndFlush(ScheduleProposalEntity.from(proposal)).toDomain();
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return proposals.findByIdAndUserId(id, userId).map(ScheduleProposalEntity::toDomain);
    }

    @Override
    public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
        return proposals.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status.name()).stream()
                .map(ScheduleProposalEntity::toDomain)
                .toList();
    }
}
