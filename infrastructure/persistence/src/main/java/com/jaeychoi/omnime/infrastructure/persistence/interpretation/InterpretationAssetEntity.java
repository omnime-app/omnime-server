package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 해석 한 건이 무엇을 보고 만들어졌는지. {@code interpretations}와 {@code assets}를 잇는 링크 행이다.
 *
 * <p>연관({@code @ManyToOne})으로 매핑하지 않는다. 이 저장소의 엔티티는 전부 평평한 컬럼이고, 제안을
 * 읽는 경로는 자산 <b>id</b>만 필요하다 — 메타데이터는 소유자까지 확인해서 따로 읽는다.
 */
@Entity
@Table(name = "interpretation_assets")
@IdClass(InterpretationAssetId.class)
class InterpretationAssetEntity {

    @Id
    @Column(name = "interpretation_id")
    private UUID interpretationId;

    @Id
    @Column(name = "asset_id")
    private UUID assetId;

    /** 사용자가 고른 순서. 이 값이 없으면 세 장을 올렸을 때 보여 주는 차례가 매번 달라진다. */
    @Column(name = "position", nullable = false)
    private short position;

    protected InterpretationAssetEntity() {}

    InterpretationAssetEntity(UUID interpretationId, UUID assetId, short position) {
        this.interpretationId = interpretationId;
        this.assetId = assetId;
        this.position = position;
    }

    UUID interpretationId() {
        return interpretationId;
    }

    UUID assetId() {
        return assetId;
    }
}
