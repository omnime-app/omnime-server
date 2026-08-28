package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

/**
 * 사용자가 접수한 문의 한 건. {@code contactEmail}은 답변받을 주소로, 없으면 {@code null}이다(가입
 * 이메일이 아닌 별도 연락처를 원하는 경우를 위한 선택 항목).
 */
public record Inquiry(
        UUID id,
        UUID userId,
        InquiryCategory category,
        String title,
        String content,
        String contactEmail,
        InquiryStatus status) {

    public static Inquiry receive(
            UUID userId, InquiryCategory category, String title, String content, String contactEmail) {
        return new Inquiry(UUID.randomUUID(), userId, category, title, content, contactEmail, InquiryStatus.RECEIVED);
    }
}
