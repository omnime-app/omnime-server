package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 문의함 목록의 한 줄. 본문·답변은 싣지 않는다 — 목록은 무엇을 보냈고 답이 왔는지만 보이면 되고, 글은 상세에서 읽는다.
 *
 * @param answeredAt 아직 답이 없으면 {@code null}
 * @param unreadAnswer 답이나 중간 안내가 마지막으로 연 뒤에 왔다 — 앱의 점이 이것을 그린다. 이름은 답만 보던 때의 것이다. 앱 1.12.0이 이
 *     이름으로 읽으므로 바꾸지 않는다
 */
public record InquirySummary(
        UUID id,
        InquiryCategory category,
        String title,
        InquiryStatus status,
        Instant createdAt,
        Instant answeredAt,
        boolean unreadAnswer) {}
