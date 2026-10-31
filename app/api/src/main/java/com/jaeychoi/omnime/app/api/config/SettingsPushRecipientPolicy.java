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
 * <p>설정 행이 아직 없으면 {@link NotificationSettings#defaults}로 판정한다 — 갈래는 모두 켜짐이라 받지만,
 * <b>광고성 정보는 동의 시각이 비어 있어 받지 않는다.</b> 행이 없다고 전부 받는 것으로 보면 동의한 적이 없는
 * 사람에게 광고가 나간다. 여기서 행을 만들지 않는 이유는 발송 경로가 읽기만으로 끝나야 하기 때문이다.
 */
@RequiredArgsConstructor
final class SettingsPushRecipientPolicy implements PushRecipientPolicy {

    private final NotificationSettingsRepository settings;

    @Override
    public boolean acceptsPush(UUID userId, NotificationCategory category) {
        NotificationSettings stored =
                settings.findByUserId(userId).orElseGet(() -> NotificationSettings.defaults(userId));
        return accepts(stored, category);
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
            case REQUESTED_ANALYSIS -> stored.requestedAnalysisEnabled();
            case EVENT_REMINDER -> stored.eventReminderEnabled();
            case HELD_REQUEST -> stored.heldRequestEnabled();
            case SHARED_CHALLENGE -> stored.sharedChallengeEnabled();
            case TEAM -> stored.teamEnabled();
            case SHIFT_OVERTIME_ASK -> stored.shiftOvertimeAskEnabled();
            case MARKETING -> stored.marketingEnabled() && stored.marketingPushEnabled();
                // 내가 보낸 신고의 처리 소식·문의 답변 — 내 요청에 대한 답이라 갈래 스위치가 없고 마스터만 따른다.
            case MODERATION -> true;
        };
    }
}
