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

    @Column(name = "schedule_reminder_enabled", nullable = false)
    private boolean scheduleReminderEnabled;

    @Column(name = "ai_suggestion_enabled", nullable = false)
    private boolean aiSuggestionEnabled;

    @Column(name = "marketing_enabled", nullable = false)
    private boolean marketingEnabled;

    @Column(name = "marketing_agreed_at")
    private Instant marketingAgreedAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    protected NotificationSettingsEntity() {}

    private NotificationSettingsEntity(
            UUID userId,
            boolean scheduleReminderEnabled,
            boolean aiSuggestionEnabled,
            boolean marketingEnabled,
            Instant marketingAgreedAt) {
        this.userId = userId;
        this.scheduleReminderEnabled = scheduleReminderEnabled;
        this.aiSuggestionEnabled = aiSuggestionEnabled;
        this.marketingEnabled = marketingEnabled;
        this.marketingAgreedAt = marketingAgreedAt;
    }

    static NotificationSettingsEntity from(NotificationSettings settings) {
        return new NotificationSettingsEntity(
                settings.userId(),
                settings.scheduleReminderEnabled(),
                settings.aiSuggestionEnabled(),
                settings.marketingEnabled(),
                settings.marketingAgreedAt());
    }

    NotificationSettings toDomain() {
        return new NotificationSettings(
                userId, scheduleReminderEnabled, aiSuggestionEnabled, marketingEnabled, marketingAgreedAt);
    }
}
