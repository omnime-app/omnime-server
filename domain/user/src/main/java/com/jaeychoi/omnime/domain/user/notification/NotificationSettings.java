package com.jaeychoi.omnime.domain.user.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * 알림 수신 설정. 푸시는 마스터 스위치 하나({@code pushEnabled})고, 마케팅 수신은 별도 동의 이력이
 * 필요해서 따로 둔다.
 *
 * <p>마케팅 수신 여부는 {@code marketingAgreedAt} 하나가 진실이다 — 값이 있으면 수신 동의, 비어 있으면
 * 미동의다. 정보통신망법상 남겨야 하는 것이 동의 시각이라, 같은 사실을 boolean으로 한 번 더 들고 있으면
 * 둘이 어긋날 수 있고 그때 어느 쪽이 맞는지 판단할 근거가 없다.
 */
public record NotificationSettings(UUID userId, boolean pushEnabled, Instant marketingAgreedAt) {

    public static NotificationSettings defaults(UUID userId) {
        return new NotificationSettings(userId, true, null);
    }

    public boolean marketingEnabled() {
        return marketingAgreedAt != null;
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다. 마케팅 수신은 켜는 순간의 시각을 기록하고 끄면 비운다. 이미 켜져
     * 있는데 다시 켜면 처음 동의한 시각을 그대로 둔다 — 동의 시각은 갱신 대상이 아니다.
     */
    public NotificationSettings applying(NotificationSettingsUpdate update, Instant now) {
        boolean newPushEnabled = update.pushEnabled() != null ? update.pushEnabled() : pushEnabled;

        Instant newMarketingAgreedAt = marketingAgreedAt;
        if (Boolean.TRUE.equals(update.marketingEnabled())) {
            newMarketingAgreedAt = marketingEnabled() ? marketingAgreedAt : now;
        } else if (Boolean.FALSE.equals(update.marketingEnabled())) {
            newMarketingAgreedAt = null;
        }

        return new NotificationSettings(userId, newPushEnabled, newMarketingAgreedAt);
    }
}
