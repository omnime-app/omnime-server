package com.jaeychoi.omnime.domain.admin.account;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 이메일(대소문자 무시)의 관리자 계정이 이미 있다. HTTP 409 {@code ADMIN_EMAIL_TAKEN}. 메시지에 이메일을 싣지 않는다. */
public class AdminEmailTakenException extends DomainException {

    public AdminEmailTakenException() {
        super("An admin with this email already exists");
    }
}
