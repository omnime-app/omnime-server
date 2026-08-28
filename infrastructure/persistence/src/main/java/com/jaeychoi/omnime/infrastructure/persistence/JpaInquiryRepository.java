package com.jaeychoi.omnime.infrastructure.persistence;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;

final class JpaInquiryRepository implements InquiryRepository {

    private final InquiryJpaRepository inquiries;

    JpaInquiryRepository(InquiryJpaRepository inquiries) {
        this.inquiries = inquiries;
    }

    @Override
    public Inquiry save(Inquiry inquiry) {
        return inquiries.saveAndFlush(InquiryEntity.from(inquiry)).toDomain();
    }
}
