package com.jaeychoi.omnime.domain.billing.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * 구독 하나({@code originalTransactionId})의 앞날. 거래는 지난 결제의 기록이고, 이것은 다음 결제가 어떻게 될지다.
 *
 * @param autoRenew 꺼져 있으면 해지 예정
 * @param gracePeriodExpiresAt 결제 실패 유예의 끝. 이때까지는 기간이 지나도 Plus다
 * @param signedAt Apple이 이 내용에 서명한 시각. 더 옛날 소식이 새 상태를 덮지 않게 한다
 */
public record SubscriptionState(
        String originalTransactionId, UUID userId, boolean autoRenew, Instant gracePeriodExpiresAt, Instant signedAt) {

    public boolean inGracePeriodAt(Instant now) {
        return gracePeriodExpiresAt != null && now.isBefore(gracePeriodExpiresAt);
    }
}
