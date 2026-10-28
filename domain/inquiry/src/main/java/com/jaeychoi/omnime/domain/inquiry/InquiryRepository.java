package com.jaeychoi.omnime.domain.inquiry;

public interface InquiryRepository {

    /** 새 문의를 저장한다. 접수는 갱신되지 않으므로 저장만 있다 — 사용자가 자기 문의를 읽는 일은 {@link InquiryInbox}가 한다. */
    Inquiry save(Inquiry inquiry);
}
