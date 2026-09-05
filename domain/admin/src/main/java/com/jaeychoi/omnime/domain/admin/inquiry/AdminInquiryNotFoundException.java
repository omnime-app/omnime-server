package com.jaeychoi.omnime.domain.admin.inquiry;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 문의가 없다. 작성자 계정이 통째로 지워지면 문의도 함께 사라지므로 그 경우도 여기로 온다. */
public class AdminInquiryNotFoundException extends DomainException {

    public AdminInquiryNotFoundException(UUID inquiryId) {
        super("admin inquiry not found: " + inquiryId);
    }
}
