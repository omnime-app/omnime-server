package com.jaeychoi.omnime.infrastructure.persistence.category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface ScheduleCategoryJpaRepository extends JpaRepository<ScheduleCategoryEntity, UUID> {

    List<ScheduleCategoryEntity> findByUserIdOrderBySortOrderAscCreatedAtAsc(UUID userId);

    Optional<ScheduleCategoryEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<ScheduleCategoryEntity> findByUserIdAndBuiltInKey(UUID userId, String builtInKey);

    boolean existsByUserIdAndName(UUID userId, String name);

    long countByUserId(UUID userId);
}
