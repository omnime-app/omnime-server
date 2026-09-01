package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 변경·취소 제안이 실제로 가리키는 일정. 하나일 수도 여럿일 수도 있다.
 *
 * <p>{@link InterpretationTargetCandidateEntity}와 <b>다른 테이블</b>인 이유는 둘이 다른 것이기
 * 때문이다 — 후보는 서버가 제시한 것이라 순위와 점수를 갖고, 이쪽은 실제로 적용될 것이다. 한 테이블에
 * 플래그로 합치면 "점수는 있는데 안 골린 것"과 "골랐는데 점수가 없는 것"이 같은 줄에 앉는다.
 */
@Entity
@Table(name = "interpretation_targets")
@IdClass(InterpretationTargetId.class)
class InterpretationTargetEntity {

    @Id
    @Column(name = "interpretation_id")
    private UUID interpretationId;

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    /** 사용자가 고른 순서. 실패한 대상을 되짚어 보여줄 때 화면에 보이던 차례를 그대로 쓴다. */
    @Column(name = "position", nullable = false)
    private short position;

    protected InterpretationTargetEntity() {}

    InterpretationTargetEntity(UUID interpretationId, UUID scheduleId, short position) {
        this.interpretationId = interpretationId;
        this.scheduleId = scheduleId;
        this.position = position;
    }

    UUID interpretationId() {
        return interpretationId;
    }

    UUID scheduleId() {
        return scheduleId;
    }
}
