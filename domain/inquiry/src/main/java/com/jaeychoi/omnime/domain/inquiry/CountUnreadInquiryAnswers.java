package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 답이 왔는데 아직 열어 보지 않은 내 문의 수 — 문의함 버튼과 설정의 문의하기 줄에 점을 켤지. */
@RequiredArgsConstructor
public class CountUnreadInquiryAnswers {

    private final InquiryInbox inbox;

    public long count(UUID userId) {
        return inbox.countUnreadAnswers(userId);
    }
}
