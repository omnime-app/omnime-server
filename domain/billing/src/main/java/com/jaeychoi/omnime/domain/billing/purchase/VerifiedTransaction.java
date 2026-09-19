package com.jaeychoi.omnime.domain.billing.purchase;

import java.time.Instant;
import java.util.UUID;

/**
 * Apple 서명을 검증하고 꺼낸 거래 하나. <b>검증을 지나지 않은 값으로는 만들지 않는다</b> — 이 타입이 있다는
 * 것이 곧 Apple이 이 거래를 보증했다는 뜻이다.
 *
 * @param transactionId 이 결제 한 번. 구독은 갱신마다 새 값이다
 * @param originalTransactionId 구독 하나를 묶는 값. 갱신해도 그대로다
 * @param appAccountToken 구매할 때 앱이 실은 Omnime 사용자 ID. 앱이 싣지 않았으면 없다
 * @param familyShared 가족 공유로 받은 것인지 — 받지 않는다
 * @param expiresAt 구독이 끝나는 시각. 1회 구매는 없다
 * @param revokedAt Apple이 환불 등으로 거둔 시각. 거두지 않았으면 없다
 * @param freeTrial 무료 체험으로 시작한 기간인지
 * @param signedAt Apple이 이 내용에 서명한 시각. 같은 거래의 소식이 순서가 뒤바뀌어 오면 이것으로 어느 것이
 *     새것인지 가린다
 */
public record VerifiedTransaction(
        String transactionId,
        String originalTransactionId,
        String productId,
        UUID appAccountToken,
        boolean familyShared,
        StoreEnvironment environment,
        Instant purchasedAt,
        Instant expiresAt,
        Instant revokedAt,
        boolean freeTrial,
        Instant signedAt) {}
