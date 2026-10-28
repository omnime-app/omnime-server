package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;

/**
 * 답 전에 운영자가 보낸 중간 안내 한 줄. 보낸 관리자는 싣지 않는다 — 답과 같이 "Omnime의 안내"다.
 *
 * @param body 나가는 문 검사를 지나 알림과 함께 나간 글 그대로
 */
public record InquiryNote(String body, Instant createdAt) {}
