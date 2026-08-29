package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 입력 소스별 자동화 모드 재정의. 소스 종류가 늘어날 때마다 {@code automation_settings}에 컬럼을
 * 추가하지 않기 위해 별도 테이블로 둔다(V13).
 */
@Entity
@Table(name = "automation_source_overrides")
@IdClass(AutomationSourceOverrideId.class)
class AutomationSourceOverrideEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "source_kind")
    private String sourceKind;

    @Column(name = "mode", nullable = false)
    private String mode;

    protected AutomationSourceOverrideEntity() {}

    AutomationSourceOverrideEntity(UUID userId, String sourceKind, String mode) {
        this.userId = userId;
        this.sourceKind = sourceKind;
        this.mode = mode;
    }

    UUID userId() {
        return userId;
    }

    String sourceKind() {
        return sourceKind;
    }

    String mode() {
        return mode;
    }
}
