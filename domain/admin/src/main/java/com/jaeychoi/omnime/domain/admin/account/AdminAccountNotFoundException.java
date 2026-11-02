package com.jaeychoi.omnime.domain.admin.account;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다루려는 관리자 계정이 없다. HTTP 404 {@code ADMIN_NOT_FOUND}. */
public class AdminAccountNotFoundException extends DomainException {

    public AdminAccountNotFoundException(UUID adminId) {
        super("Admin not found: " + adminId);
    }
}
