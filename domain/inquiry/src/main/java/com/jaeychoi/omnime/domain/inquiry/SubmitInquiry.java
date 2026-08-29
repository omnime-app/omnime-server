package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 사용자의 문의를 접수한다. */
@RequiredArgsConstructor
public class SubmitInquiry {

    private final InquiryRepository inquiries;

    public Inquiry submit(UUID userId, InquiryCategory category, String title, String content, String contactEmail) {
        return inquiries.save(Inquiry.receive(userId, category, title, content, contactEmail));
    }
}
