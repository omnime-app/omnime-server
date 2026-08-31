package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface InterpretationAssetJpaRepository extends JpaRepository<InterpretationAssetEntity, InterpretationAssetId> {

    List<InterpretationAssetEntity> findByInterpretationIdOrderByPosition(UUID interpretationId);

    /** 인박스 목록이 제안마다 질의를 따로 내지 않게, 한 번에 읽고 메모리에서 나눈다. */
    List<InterpretationAssetEntity> findByInterpretationIdInOrderByPosition(Collection<UUID> interpretationIds);
}
