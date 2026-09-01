package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface InterpretationTargetCandidateJpaRepository
        extends JpaRepository<InterpretationTargetCandidateEntity, InterpretationTargetCandidateId> {

    List<InterpretationTargetCandidateEntity> findByInterpretationIdOrderByPosition(UUID interpretationId);

    /** 인박스 목록이 제안마다 질의를 따로 내지 않게, 한 번에 읽고 메모리에서 나눈다. */
    List<InterpretationTargetCandidateEntity> findByInterpretationIdInOrderByPosition(
            Collection<UUID> interpretationIds);

    /** 사용자가 대상을 고르면 남은 후보는 뜻이 없다. */
    void deleteByInterpretationId(UUID interpretationId);
}
