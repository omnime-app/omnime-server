package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;

/**
 * 읽기 전용 매핑이다. 쓰기는 {@code NotificationSettingsJpaRepository.upsert}가 조건부 upsert 한
 * 문장으로 하므로 이 엔티티로 저장하는 경로는 없다 — 그 이유는 그쪽에 적어 뒀다.
 */
@Entity
@Table(name = "notification_settings")
class NotificationSettingsEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "push_enabled", nullable = false)
    private boolean pushEnabled;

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

    @Column(name = "shared_challenge_enabled", nullable = false)
    private boolean sharedChallengeEnabled;

    @Column(name = "team_enabled", nullable = false)
    private boolean teamEnabled;

    @Column(name = "shift_overtime_ask_enabled", nullable = false)
    private boolean shiftOvertimeAskEnabled;

    /**
     * 읽지도 쓰지도 않지만 매핑은 남긴다. {@code ddl-auto=validate}가 컬럼을 확인하는 자리이고,
     * 값을 찍는 것은 upsert 문의 {@code CLOCK_TIMESTAMP()}다 — DB 기본값은 삽입에만 걸리고 이 표에는
     * 트리거가 없어서, 맡겨 두면 <b>최종 수정 시각이 아니라 최초 삽입 시각</b>이 영원히 남는다.
     */
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    protected NotificationSettingsEntity() {}

    NotificationSettings toDomain() {
        return new NotificationSettings(
                userId,
                pushEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingAgreedAt,
                sharedChallengeEnabled,
                teamEnabled,
                shiftOvertimeAskEnabled);
    }
}
