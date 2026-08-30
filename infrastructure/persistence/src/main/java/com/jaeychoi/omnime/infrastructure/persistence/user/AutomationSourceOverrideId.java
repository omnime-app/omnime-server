package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link AutomationSourceOverrideEntity}의 복합키. {@code @IdClass}는 필드명과 타입이 엔티티의
 * {@code @Id} 필드와 일치할 것을 요구한다.
 */
class AutomationSourceOverrideId implements Serializable {

    private UUID userId;
    private String sourceKind;

    protected AutomationSourceOverrideId() {}

    AutomationSourceOverrideId(UUID userId, String sourceKind) {
        this.userId = userId;
        this.sourceKind = sourceKind;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AutomationSourceOverrideId that)) {
            return false;
        }
        return Objects.equals(userId, that.userId) && Objects.equals(sourceKind, that.sourceKind);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, sourceKind);
    }
}
