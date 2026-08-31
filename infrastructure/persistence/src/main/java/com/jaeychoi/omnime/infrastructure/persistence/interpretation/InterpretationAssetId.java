package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link InterpretationAssetEntity}의 복합키. {@code @IdClass}는 필드명과 타입이 엔티티의
 * {@code @Id} 필드와 일치할 것을 요구한다.
 */
class InterpretationAssetId implements Serializable {

    private UUID interpretationId;
    private UUID assetId;

    protected InterpretationAssetId() {}

    InterpretationAssetId(UUID interpretationId, UUID assetId) {
        this.interpretationId = interpretationId;
        this.assetId = assetId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof InterpretationAssetId that)) {
            return false;
        }
        return Objects.equals(interpretationId, that.interpretationId) && Objects.equals(assetId, that.assetId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(interpretationId, assetId);
    }
}
