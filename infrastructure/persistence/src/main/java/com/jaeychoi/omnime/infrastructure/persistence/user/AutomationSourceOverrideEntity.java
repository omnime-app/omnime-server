package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 입력 출처별 자동화 모드 재정의. 출처가 늘어날 때마다 {@code automation_settings}에 컬럼을 추가하지
 * 않기 위해 별도 테이블로 둔다(V13).
 *
 * <p>{@code source_kind}는 열린 문자열 키다. 연동 제공자 키가 그대로 들어올 수 있어야 해서 V38에서
 * {@code integration_providers.provider_key}와 같은 길이(32)로 맞췄고, 값은 소문자로 정규화된다.
 */
@Entity
@Table(name = "automation_source_overrides")
@IdClass(AutomationSourceOverrideId.class)
class AutomationSourceOverrideEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "source_kind", length = 32)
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
