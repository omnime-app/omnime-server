package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchor;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorKind;

/** 판정의 기준 문장 하나. 문장은 사람이 넣고 벡터는 서버가 채운다. */
@Entity
@Table(name = "interpretation_relevance_anchors")
class RelevanceAnchorEntity {

    private static final int EMBEDDING_DIMENSIONS = 384;

    @Id
    private UUID id;

    @Column(nullable = false)
    private String kind;

    @Column(nullable = false)
    private String text;

    /** 비어 있으면 아직 뜨지 않은 것이다. 마이그레이션은 외부 호출을 할 수 없어 문장만 넣는다. */
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = EMBEDDING_DIMENSIONS)
    @Column(name = "embedding")
    private float[] embedding;

    @Column(name = "model")
    private String model;

    @Column(nullable = false)
    private boolean active;

    protected RelevanceAnchorEntity() {}

    RelevanceAnchor toDomain() {
        List<Float> values = new ArrayList<>();
        if (embedding != null) {
            for (float value : embedding) {
                values.add(value);
            }
        }
        return new RelevanceAnchor(id, RelevanceAnchorKind.valueOf(kind), text, values, model);
    }
}
