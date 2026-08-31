package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface ScheduleProposalJpaRepository extends JpaRepository<ScheduleProposalEntity, UUID> {

    Optional<ScheduleProposalEntity> findByIdAndUserId(UUID id, UUID userId);

    List<ScheduleProposalEntity> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, String status);

    List<ScheduleProposalEntity> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<ScheduleProposalEntity> findByUserIdAndGroupIdIn(UUID userId, Collection<UUID> groupIds);
}
