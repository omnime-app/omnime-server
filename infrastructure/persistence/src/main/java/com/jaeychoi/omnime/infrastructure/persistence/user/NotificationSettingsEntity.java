package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.UpdateTimestamp;

import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;

@Entity
@Table(name = "notification_settings")
class NotificationSettingsEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "push_enabled", nullable = false)
    private boolean pushEnabled;

    @Column(name = "connected_source_enabled", nullable = false)
    private boolean connectedSourceEnabled;

    @Column(name = "requested_analysis_enabled", nullable = false)
    private boolean requestedAnalysisEnabled;

    @Column(name = "event_reminder_enabled", nullable = false)
    private boolean eventReminderEnabled;

    @Column(name = "held_request_enabled", nullable = false)
    private boolean heldRequestEnabled;

    @Column(name = "marketing_push_enabled", nullable = false)
    private boolean marketingPushEnabled;

    @Column(name = "marketing_agreed_at")
    private Instant marketingAgreedAt;

    /**
     * 저장할 때마다 다시 찍는다. DB 기본값은 삽입에만 걸리고 이 표에는 트리거가 없어서,
     * 맡겨 두면 <b>최종 수정 시각이 아니라 최초 삽입 시각</b>이 영원히 남는다.
     */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    protected NotificationSettingsEntity() {}

    private NotificationSettingsEntity(NotificationSettings settings) {
        userId = settings.userId();
        pushEnabled = settings.pushEnabled();
        connectedSourceEnabled = settings.connectedSourceEnabled();
        requestedAnalysisEnabled = settings.requestedAnalysisEnabled();
        eventReminderEnabled = settings.eventReminderEnabled();
        heldRequestEnabled = settings.heldRequestEnabled();
        marketingPushEnabled = settings.marketingPushEnabled();
        Instant marketingAgreedAt = settings.marketingAgreedAt();
        // DB 눈금은 마이크로초다. 그대로 두면 저장이 돌려준 값과 다시 읽은 값이 갈린다 —
        // 심는 쪽에서 접어 두 값을 같게 만든다. 내림인 이유는 동의 시각이 실제보다 뒤로 밀려서는
        // 안 되기 때문이다.
        this.marketingAgreedAt = marketingAgreedAt == null ? null : marketingAgreedAt.truncatedTo(ChronoUnit.MICROS);
    }

    static NotificationSettingsEntity from(NotificationSettings settings) {
        return new NotificationSettingsEntity(settings);
    }

    NotificationSettings toDomain() {
        return new NotificationSettings(
                userId,
                pushEnabled,
                connectedSourceEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingAgreedAt);
    }
}
