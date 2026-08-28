package com.jaeychoi.omnime.domain.user;

import java.time.Instant;
import java.util.UUID;

public record NotificationSettings(
        UUID userId,
        boolean scheduleReminderEnabled,
        boolean aiSuggestionEnabled,
        boolean marketingEnabled,
        Instant marketingAgreedAt) {

    public static NotificationSettings defaults(UUID userId) {
        return new NotificationSettings(userId, true, true, false, null);
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다. 마케팅 수신 동의는 정보통신망법상 동의 시각을 남겨야 해서,
     * false에서 true로 바뀌는 순간의 시각을 기록하고 true에서 false로 바뀌면 비운다.
     */
    public NotificationSettings applying(NotificationSettingsUpdate update, Instant now) {
        boolean newScheduleReminderEnabled =
                update.scheduleReminderEnabled() != null ? update.scheduleReminderEnabled() : scheduleReminderEnabled;
        boolean newAiSuggestionEnabled =
                update.aiSuggestionEnabled() != null ? update.aiSuggestionEnabled() : aiSuggestionEnabled;
        boolean newMarketingEnabled = update.marketingEnabled() != null ? update.marketingEnabled() : marketingEnabled;

        Instant newMarketingAgreedAt = marketingAgreedAt;
        if (newMarketingEnabled && !marketingEnabled) {
            newMarketingAgreedAt = now;
        } else if (!newMarketingEnabled && marketingEnabled) {
            newMarketingAgreedAt = null;
        }

        return new NotificationSettings(
                userId, newScheduleReminderEnabled, newAiSuggestionEnabled, newMarketingEnabled, newMarketingAgreedAt);
    }
}
