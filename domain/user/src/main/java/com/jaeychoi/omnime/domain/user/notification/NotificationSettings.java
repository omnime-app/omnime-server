package com.jaeychoi.omnime.domain.user.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * 알림 수신 설정.
 *
 * <p>{@code pushEnabled}가 마스터 스위치고, 그 아래 네 갈래가 각자의 스위치를 갖는다. 갈래를 나눈
 * 기준은 사용자가 그 알림을 어떻게 만나는가다 — 내가 부르지 않았는데 오는 것(연동 서비스가 찾은
 * 일정)과 내가 기다리고 있던 결과(직접 요청한 분석)는, 둘 다 AI가 만든 것이지만 꺼 두고 싶은 이유가
 * 서로 다르다. 마스터가 꺼져 있으면 아래 값이 무엇이든 아무것도 보내지 않는다.
 *
 * <p>마케팅 수신은 별도 동의 이력이 필요해서 갈래가 아니라 따로 둔다. 수신 여부는
 * {@code marketingAgreedAt} 하나가 진실이다 — 값이 있으면 동의, 비어 있으면 미동의다. 정보통신망법상
 * 남겨야 하는 것이 동의 시각이라, 같은 사실을 boolean으로 한 번 더 들고 있으면 둘이 어긋날 수 있고
 * 그때 어느 쪽이 맞는지 판단할 근거가 없다.
 */
public record NotificationSettings(
        UUID userId,
        boolean pushEnabled,
        boolean connectedSourceEnabled,
        boolean requestedAnalysisEnabled,
        boolean eventReminderEnabled,
        boolean heldRequestEnabled,
        boolean marketingPushEnabled,
        Instant marketingAgreedAt) {

    /**
     * 새 사용자는 모두 켜진 상태로 시작한다. 갈래를 나누기 전에 가입한 사용자도 마이그레이션이 같은
     * 값을 넣어 두므로, 이 배포가 켜져 있던 알림을 조용히 끄는 일은 없다.
     */
    public static NotificationSettings defaults(UUID userId) {
        return of(userId, true, null);
    }

    /** 갈래를 모두 켠 설정. 갈래별 선택이 없던 시절과 같은 상태다. */
    public static NotificationSettings of(UUID userId, boolean pushEnabled, Instant marketingAgreedAt) {
        return new NotificationSettings(userId, pushEnabled, true, true, true, true, true, marketingAgreedAt);
    }

    public boolean marketingEnabled() {
        return marketingAgreedAt != null;
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다. 마케팅 수신은 켜는 순간의 시각을 기록하고 끄면 비운다. 이미 켜져
     * 있는데 다시 켜면 처음 동의한 시각을 그대로 둔다 — 동의 시각은 갱신 대상이 아니다.
     */
    public NotificationSettings applying(NotificationSettingsUpdate update, Instant now) {
        return new NotificationSettings(
                userId,
                applied(update.pushEnabled(), pushEnabled),
                applied(update.connectedSourceEnabled(), connectedSourceEnabled),
                applied(update.requestedAnalysisEnabled(), requestedAnalysisEnabled),
                applied(update.eventReminderEnabled(), eventReminderEnabled),
                applied(update.heldRequestEnabled(), heldRequestEnabled),
                applied(update.marketingPushEnabled(), marketingPushEnabled),
                marketingAgreedAtAfter(update.marketingEnabled(), now));
    }

    private static boolean applied(Boolean requested, boolean current) {
        return requested != null ? requested : current;
    }

    private Instant marketingAgreedAtAfter(Boolean requested, Instant now) {
        if (Boolean.TRUE.equals(requested)) {
            return marketingEnabled() ? marketingAgreedAt : now;
        }
        if (Boolean.FALSE.equals(requested)) {
            return null;
        }
        return marketingAgreedAt;
    }
}
