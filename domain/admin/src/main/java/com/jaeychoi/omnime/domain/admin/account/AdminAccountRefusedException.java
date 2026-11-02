package com.jaeychoi.omnime.domain.admin.account;

import com.jaeychoi.omnime.support.common.DomainException;

/** 서버가 막는 계정 바꾸기. 이유마다 응답 코드가 갈린다 — {@link Reason}. */
public class AdminAccountRefusedException extends DomainException {

    public enum Reason {
        /** 자기 계정의 역할을 바꾸거나 자기를 정지하려 했다. HTTP 400 {@code ADMIN_SELF_CHANGE}. */
        SELF,
        /** 이 변경 뒤 정지되지 않은 OWNER가 하나도 남지 않는다. HTTP 409 {@code ADMIN_LAST_OWNER}. */
        LAST_OWNER,
        /** 초기 비밀번호가 12자보다 짧거나 72바이트(bcrypt 한계)보다 길다. HTTP 400 {@code ADMIN_PASSWORD_INVALID}. */
        PASSWORD
    }

    private final Reason reason;

    public AdminAccountRefusedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
