package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.marketing.MarketingConsent;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.PushRecipientPolicy;

import lombok.RequiredArgsConstructor;

/**
 * 받는 사람 수를 세는 쪽이 발송과 <b>같은 판정</b>을 쓰게 하는 자리. 광고성 정보의 수신 규칙(동의 + 마케팅 푸시 켬)은
 * {@link SettingsPushRecipientPolicy}의 {@code MARKETING} 갈래 하나에만 있고, 여기는 그것을 그대로 묻는다.
 *
 * <p>규칙을 여기에 다시 쓰지 않는 이유는 어긋나는 날 때문이다. 화면이 센 수와 실제로 나간 수가 다르거나, 더 나쁘게는
 * 화면이 동의하지 않은 사람을 세고 운영자가 그 숫자를 믿고 보낸다.
 */
@RequiredArgsConstructor
final class PolicyMarketingConsent implements MarketingConsent {

    private final PushRecipientPolicy policy;

    @Override
    public boolean consents(UUID userId) {
        return policy.acceptsPush(userId, NotificationCategory.MARKETING);
    }
}
