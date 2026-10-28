package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 마지막으로 연 뒤에 답이나 중간 안내가 온 내 문의 수 — 문의함 버튼과 설정의 문의하기 줄에 점을 켤지. 이름은 답만 세던 때의 것이다.
 */
@RequiredArgsConstructor
public class CountUnreadInquiryAnswers {

    private final InquiryInbox inbox;

    public long count(UUID userId) {
        return inbox.countUnread(userId);
    }
}
