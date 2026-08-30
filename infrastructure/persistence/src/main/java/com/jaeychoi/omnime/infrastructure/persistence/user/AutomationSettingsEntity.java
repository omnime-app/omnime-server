package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    @Column(name = "updated_at", insertable = false, updatable = false)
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
