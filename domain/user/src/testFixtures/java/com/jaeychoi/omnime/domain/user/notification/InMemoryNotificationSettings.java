package com.jaeychoi.omnime.domain.user.notification;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 사용자당 한 벌만 남는 알림 설정. 실제 어댑터처럼 패치가 지목한 칸만 덮어쓴다. */
public final class InMemoryNotificationSettings implements NotificationSettingsRepository {

    private final Map<UUID, NotificationSettings> stored = new HashMap<>();

    @Override
    public Optional<NotificationSettings> findByUserId(UUID userId) {
        return Optional.ofNullable(stored.get(userId));
    }

    @Override
    public NotificationSettings apply(NotificationSettingsPatch patch) {
        NotificationSettings merged =
                stored.containsKey(patch.userId()) ? merge(stored.get(patch.userId()), patch) : patch.values();
        stored.put(patch.userId(), merged);
        return merged;
    }

    /** 시험이 상태를 심는 통로다. 포트에는 없다 — 통째로 쓰는 저장은 프로덕션 경로에 남기지 않았다. */
    public NotificationSettings save(NotificationSettings settings) {
        stored.put(settings.userId(), settings);
        return settings;
    }

    private static NotificationSettings merge(NotificationSettings current, NotificationSettingsPatch patch) {
        NotificationSettings values = patch.values();
        return new NotificationSettings(
                current.userId(),
                pick(patch, NotificationSettingsField.PUSH_ENABLED, values.pushEnabled(), current.pushEnabled()),
                pick(
                        patch,
                        NotificationSettingsField.REQUESTED_ANALYSIS_ENABLED,
                        values.requestedAnalysisEnabled(),
                        current.requestedAnalysisEnabled()),
                pick(
                        patch,
                        NotificationSettingsField.EVENT_REMINDER_ENABLED,
                        values.eventReminderEnabled(),
                        current.eventReminderEnabled()),
                pick(
                        patch,
                        NotificationSettingsField.HELD_REQUEST_ENABLED,
                        values.heldRequestEnabled(),
                        current.heldRequestEnabled()),
                pick(
                        patch,
                        NotificationSettingsField.MARKETING_PUSH_ENABLED,
                        values.marketingPushEnabled(),
                        current.marketingPushEnabled()),
                patch.writes(NotificationSettingsField.MARKETING_AGREED_AT)
                        ? values.marketingAgreedAt()
                        : current.marketingAgreedAt(),
                pick(
                        patch,
                        NotificationSettingsField.SHARED_CHALLENGE_ENABLED,
                        values.sharedChallengeEnabled(),
                        current.sharedChallengeEnabled()),
                pick(patch, NotificationSettingsField.TEAM_ENABLED, values.teamEnabled(), current.teamEnabled()),
                pick(
                        patch,
                        NotificationSettingsField.SHIFT_OVERTIME_ASK_ENABLED,
                        values.shiftOvertimeAskEnabled(),
                        current.shiftOvertimeAskEnabled()));
    }

    private static boolean pick(
            NotificationSettingsPatch patch, NotificationSettingsField field, boolean written, boolean kept) {
        return patch.writes(field) ? written : kept;
    }
}
