package com.jaeychoi.omnime.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.NotificationSettings;

@Entity
@Table(name = "notification_settings")
class NotificationSettingsEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "push_enabled", nullable = false)
    private boolean pushEnabled;

    @Column(name = "marketing_enabled", nullable = false)
    private boolean marketingEnabled;

    @Column(name = "marketing_agreed_at")
    private Instant marketingAgreedAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    protected NotificationSettingsEntity() {}

    private NotificationSettingsEntity(
            UUID userId, boolean pushEnabled, boolean marketingEnabled, Instant marketingAgreedAt) {
        this.userId = userId;
        this.pushEnabled = pushEnabled;
        this.marketingEnabled = marketingEnabled;
        this.marketingAgreedAt = marketingAgreedAt;
    }

    static NotificationSettingsEntity from(NotificationSettings settings) {
        return new NotificationSettingsEntity(
                settings.userId(), settings.pushEnabled(), settings.marketingEnabled(), settings.marketingAgreedAt());
    }

    NotificationSettings toDomain() {
        return new NotificationSettings(userId, pushEnabled, marketingEnabled, marketingAgreedAt);
    }
}
