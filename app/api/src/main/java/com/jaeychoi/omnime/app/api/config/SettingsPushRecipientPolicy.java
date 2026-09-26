package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.PushRecipientPolicy;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

import lombok.RequiredArgsConstructor;

/**
 * {@code domain:notification}과 {@code domain:user}를 엮는 유일한 지점. 수신 설정은 사용자 것이고
 * 발송은 그 모듈을 알지 못한다.
 *
 * <p>설정 행이 아직 없으면 받는 것으로 본다 — {@link NotificationSettings#defaults}가 켜짐이고, 여기서
 * 행을 만들지 않는 이유는 발송 경로가 읽기만으로 끝나야 하기 때문이다.
 */
@RequiredArgsConstructor
final class SettingsPushRecipientPolicy implements PushRecipientPolicy {

    private final NotificationSettingsRepository settings;

    @Override
    public boolean acceptsPush(UUID userId, NotificationCategory category) {
        return settings.findByUserId(userId)
                .map(stored -> accepts(stored, category))
                .orElse(true);
    }

    /**
     * 마스터가 꺼져 있으면 갈래를 볼 것도 없다. switch에 {@code default}를 두지 않는 것이 요점이다 —
     * 갈래가 늘면 여기가 컴파일에서 걸려, 아무도 끌 수 없는 알림이 새로 나가는 일이 생기지 않는다.
     *
     * <p>광고성 정보만 조건이 둘이다. <b>수신 동의가 먼저고</b> 그다음이 채널 선택이다 — 동의 없이
     * 나가면 스위치가 켜져 있었다는 것은 변명이 되지 않는다.
     */
    private static boolean accepts(NotificationSettings stored, NotificationCategory category) {
        if (!stored.pushEnabled()) {
            return false;
        }
        return switch (category) {
            case CONNECTED_SOURCE -> stored.connectedSourceEnabled();
            case REQUESTED_ANALYSIS -> stored.requestedAnalysisEnabled();
            case EVENT_REMINDER -> stored.eventReminderEnabled();
            case HELD_REQUEST -> stored.heldRequestEnabled();
            case SHARED_CHALLENGE -> stored.sharedChallengeEnabled();
            case MARKETING -> stored.marketingEnabled() && stored.marketingPushEnabled();
        };
    }
}
