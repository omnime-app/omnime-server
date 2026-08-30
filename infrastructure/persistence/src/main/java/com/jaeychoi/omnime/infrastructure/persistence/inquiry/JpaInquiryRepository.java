package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaInquiryRepository implements InquiryRepository {

    private final InquiryJpaRepository inquiries;

    @Override
    public Inquiry save(Inquiry inquiry) {
        return inquiries.saveAndFlush(InquiryEntity.from(inquiry)).toDomain();
    }
}
