package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Instant;
import java.util.UUID;

/** 시험이 문의 한 건을 만들 때 쓰는 자리. 시각과 id를 매번 손으로 적으면 읽을 것이 늘기만 한다. */
final class AdminInquiryFixtures {

    private AdminInquiryFixtures() {}

    static AdminInquiryDetail received(UUID id, Instant createdAt) {
        return new AdminInquiryDetail(
                id,
                "ACCOUNT",
                "로그인이 안 됩니다",
                "카카오로 로그인하면 튕깁니다",
                "ja****@gmail.com",
                "RECEIVED",
                createdAt,
                null,
                null,
                null,
                UUID.randomUUID(),
                "재영");
    }

    static AdminInquiryDetail answered(UUID id, Instant createdAt, Instant answeredAt) {
        AdminInquiryDetail received = received(id, createdAt);
        return new AdminInquiryDetail(
                received.id(),
                received.category(),
                received.title(),
                received.content(),
                received.contactEmail(),
                "ANSWERED",
                received.createdAt(),
                "앱을 최신으로 올려 주세요",
                answeredAt,
                "operator@omnime.test",
                received.userId(),
                received.userNickname());
    }
}
