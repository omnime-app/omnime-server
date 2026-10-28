package com.jaeychoi.omnime.domain.admin.ops;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이 문의·신고에 운영 건이 없다. HTTP 404. */
public class AdminSupportCaseNotFoundException extends DomainException {

    public AdminSupportCaseNotFoundException(UUID ownerId) {
        super("No support case for: " + ownerId);
    }
}
