package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

interface InterpretationTargetCandidateJpaRepository
        extends JpaRepository<InterpretationTargetCandidateEntity, InterpretationTargetCandidateId> {

    List<InterpretationTargetCandidateEntity> findByInterpretationIdOrderByPosition(UUID interpretationId);

    /** 인박스 목록이 제안마다 질의를 따로 내지 않게, 한 번에 읽고 메모리에서 나눈다. */
    List<InterpretationTargetCandidateEntity> findByInterpretationIdInOrderByPosition(
            Collection<UUID> interpretationIds);

    /**
     * 사용자가 대상을 고르면 남은 후보는 뜻이 없다.
     *
     * <p>{@code @Transactional}이 붙는 이유는 파생 삭제 질의가 트랜잭션을 요구하기 때문이다. 수락
     * 경로에는 감싸는 트랜잭션이 없어서, 붙이지 않으면 <b>제안은 이미 수락으로 뒤집힌 뒤에</b>
     * {@code TransactionRequiredException}이 터진다 — 일정은 그대로인데 제안만 소진된다.
     */
    @Transactional
    void deleteByInterpretationId(UUID interpretationId);
}
