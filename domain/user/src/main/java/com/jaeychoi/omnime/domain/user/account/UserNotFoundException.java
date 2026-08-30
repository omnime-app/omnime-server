package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 토큰은 유효하지만 그 사용자가 없다. 탈퇴한 계정의 토큰이 만료 전에 쓰인 경우다. */
public class UserNotFoundException extends DomainException {

    public UserNotFoundException(UUID userId) {
        super("User not found: " + userId);
    }
}
