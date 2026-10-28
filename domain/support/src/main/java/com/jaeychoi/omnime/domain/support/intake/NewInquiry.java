package com.jaeychoi.omnime.domain.support.intake;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 막 접수된 문의. 문의 모듈의 타입을 받지 않고 필요한 것만 옮겨 받는다 — 도메인끼리 잇지 않는다.
 *
 * @param category 사용자가 고른 종류의 이름(ACCOUNT·PAYMENT·BUG …)
 */
public record NewInquiry(UUID inquiryId, UUID userId, String category, Instant receivedAt) {
    public NewInquiry {
        Objects.requireNonNull(inquiryId, "inquiryId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(receivedAt, "receivedAt");
    }
}
