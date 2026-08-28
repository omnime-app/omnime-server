package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

/** 사용자의 문의를 접수한다. */
public class SubmitInquiry {

    private final InquiryRepository inquiries;

    public SubmitInquiry(InquiryRepository inquiries) {
        this.inquiries = inquiries;
    }

    public Inquiry submit(UUID userId, InquiryCategory category, String title, String content, String contactEmail) {
        return inquiries.save(Inquiry.receive(userId, category, title, content, contactEmail));
    }
}
