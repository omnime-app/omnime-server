package com.jaeychoi.omnime.domain.user.auth.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 회전된 토큰이 다시 제시됐다. 탈취로 보고 계열 전체를 폐기한 뒤 던진다. */
public class RefreshTokenReusedException extends DomainException {

    public RefreshTokenReusedException() {
        super("Refresh token was already used; the session has been revoked");
    }
}
