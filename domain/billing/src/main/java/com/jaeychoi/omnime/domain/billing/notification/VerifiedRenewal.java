package com.jaeychoi.omnime.domain.billing.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * Apple 서명을 검증하고 꺼낸 구독 갱신 정보. 거래가 "무엇을 샀나"라면 이것은 "앞으로 어떻게 되나"다.
 *
 * @param autoRenew 자동 갱신이 켜져 있는지. 꺼져 있으면 해지 예정 — 결제한 기간 끝까지는 그대로다
 * @param gracePeriodExpiresAt 결제가 실패했지만 계속 쓸 수 있는 유예의 끝. 유예 중이 아니면 없다
 */
public record VerifiedRenewal(
        String originalTransactionId, UUID appAccountToken, boolean autoRenew, Instant gracePeriodExpiresAt) {}
