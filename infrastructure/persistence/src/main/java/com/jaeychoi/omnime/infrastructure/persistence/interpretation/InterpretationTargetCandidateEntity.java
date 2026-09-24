package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 변경·취소 제안이 가리킬 수 있었던 일정. 서버가 하나를 고르지 못했을 때 사용자에게 내미는 목록이다.
 *
 * <p>jsonb 컬럼이 아니라 링크 행인 이유는 자산 링크와 같다 — 일정이 지워진 뒤에도 죽은 id가 남으면
 * 사용자에게 없는 일정을 후보로 내밀게 된다. FK가 지워진 일정을 알아서 목록에서 뺀다.
 */
@Entity
@Table(name = "interpretation_target_candidates")
@IdClass(InterpretationTargetCandidateId.class)
class InterpretationTargetCandidateEntity {

    @Id
    @Column(name = "interpretation_id")
    private UUID interpretationId;

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    /** 점수가 높은 것부터. 사용자가 가장 그럴듯한 것을 먼저 본다. */
    @Column(name = "position", nullable = false)
    private short position;

    /** 왜 이것이 후보였는지. 가중치를 실사용 분포 위에서 다시 고르려면 남아 있어야 한다. */
    @Column(name = "score")
    private Double score;

    /**
     * 문턱에 못 미친 "비슷한 일정"인지. 고를 후보와 성격이 같아 — 서버가 점수 순으로 내민 것이다 — 행을 함께
     * 쓰고, 차이는 문턱을 넘었는지뿐이다.
     */
    @Column(name = "weak", nullable = false)
    private boolean weak;

    protected InterpretationTargetCandidateEntity() {}

    InterpretationTargetCandidateEntity(UUID interpretationId, UUID scheduleId, short position, boolean weak) {
        this.interpretationId = interpretationId;
        this.scheduleId = scheduleId;
        this.position = position;
        this.weak = weak;
    }

    UUID interpretationId() {
        return interpretationId;
    }

    UUID scheduleId() {
        return scheduleId;
    }

    boolean weak() {
        return weak;
    }
}
