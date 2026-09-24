package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

interface InterpretationTargetJpaRepository extends JpaRepository<InterpretationTargetEntity, InterpretationTargetId> {

    List<InterpretationTargetEntity> findByInterpretationIdOrderByPosition(UUID interpretationId);

    /** 인박스 목록이 제안마다 질의를 따로 내지 않게, 한 번에 읽고 메모리에서 나눈다. */
    List<InterpretationTargetEntity> findByInterpretationIdInOrderByPosition(Collection<UUID> interpretationIds);

    /**
     * 대상은 후보와 달리 <b>통째로 갈린다</b>. 사용자가 고른 목록이 곧 대상이므로 남은 것을 지우고 새로
     * 넣는 편이 어느 줄이 사라졌는지 따지는 것보다 짧다.
     *
     * <p>{@code @Transactional}이 붙는 이유는 파생 삭제 질의가 트랜잭션을 요구하기 때문이다. 수락
     * 경로에는 감싸는 트랜잭션이 없어서, 붙이지 않으면 <b>제안은 이미 수락으로 뒤집힌 뒤에</b>
     * {@code TransactionRequiredException}이 터진다 — 일정은 그대로인데 제안만 소진된다.
     */
    @Transactional
    void deleteByInterpretationId(UUID interpretationId);

    /**
     * 끝난 취소에서 <b>대상이 아니게 된</b> 링크를 지운다. 최근 기록에서 짚은 대상을 사용자가 다른 일정으로 바꿔
     * 지우면, 짚었던 일정은 달력에 그대로 있어 링크가 남는다 — 남기면 기록이 지우지 않은 일정을 가리킨다.
     */
    @Transactional
    void deleteByInterpretationIdAndScheduleIdNotIn(UUID interpretationId, Collection<UUID> scheduleIds);
}
