package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 사용자의 문의를 접수하고, 저장된 뒤 운영 쪽에 넘긴다({@link InquiryIntake}). */
@RequiredArgsConstructor
public class SubmitInquiry {

    private final InquiryRepository inquiries;
    private final InquiryIntake intake;

    public SubmitInquiry(InquiryRepository inquiries) {
        this(inquiries, InquiryIntake.NONE);
    }

    public Inquiry submit(UUID userId, InquiryCategory category, String title, String content, String contactEmail) {
        Inquiry saved = inquiries.save(Inquiry.receive(userId, category, title, content, contactEmail));
        intake.received(saved);
        return saved;
    }
}
