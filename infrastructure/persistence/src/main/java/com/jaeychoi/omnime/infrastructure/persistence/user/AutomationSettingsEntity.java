package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "automation_settings")
class AutomationSettingsEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "default_mode", nullable = false)
    private String defaultMode;

    @Column(name = "minimum_confidence", nullable = false)
    private double minimumConfidence;

    /**
     * 저장할 때마다 다시 찍는다. DB 기본값은 삽입에만 걸리고 이 표에는 트리거가 없어서,
     * 맡겨 두면 <b>최종 수정 시각이 아니라 최초 삽입 시각</b>이 영원히 남는다.
     */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    protected AutomationSettingsEntity() {}

    AutomationSettingsEntity(UUID userId, String defaultMode, double minimumConfidence) {
        this.userId = userId;
        this.defaultMode = defaultMode;
        this.minimumConfidence = minimumConfidence;
    }

    UUID userId() {
        return userId;
    }

    String defaultMode() {
        return defaultMode;
    }

    double minimumConfidence() {
        return minimumConfidence;
    }
}
