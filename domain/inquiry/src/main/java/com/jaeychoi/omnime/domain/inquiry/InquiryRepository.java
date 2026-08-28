package com.jaeychoi.omnime.domain.inquiry;

public interface InquiryRepository {

    /** 새 문의를 저장한다. 접수는 갱신되지 않으므로 저장만 있고 조회/수정은 이 포트의 범위 밖이다. */
    Inquiry save(Inquiry inquiry);
}
