package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 문의함 목록의 한 줄. 본문·답변은 싣지 않는다 — 목록은 무엇을 보냈고 답이 왔는지만 보이면 되고, 글은 상세에서 읽는다.
 *
 * @param answeredAt 아직 답이 없으면 {@code null}
 * @param unreadAnswer 답이 왔는데 아직 상세를 열어 보지 않았다 — 앱의 점이 이것을 그린다
 */
public record InquirySummary(
        UUID id,
        InquiryCategory category,
        String title,
        InquiryStatus status,
        Instant createdAt,
        Instant answeredAt,
        boolean unreadAnswer) {}
