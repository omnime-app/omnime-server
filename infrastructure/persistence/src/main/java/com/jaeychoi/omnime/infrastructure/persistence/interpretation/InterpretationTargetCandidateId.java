package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link InterpretationTargetCandidateEntity}의 복합키. {@code @IdClass}는 필드명과 타입이 엔티티의
 * {@code @Id} 필드와 일치할 것을 요구한다.
 */
class InterpretationTargetCandidateId implements Serializable {

    private UUID interpretationId;
    private UUID scheduleId;

    protected InterpretationTargetCandidateId() {}

    InterpretationTargetCandidateId(UUID interpretationId, UUID scheduleId) {
        this.interpretationId = interpretationId;
        this.scheduleId = scheduleId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof InterpretationTargetCandidateId that)) {
            return false;
        }
        return Objects.equals(interpretationId, that.interpretationId) && Objects.equals(scheduleId, that.scheduleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(interpretationId, scheduleId);
    }
}
