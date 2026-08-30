package com.jaeychoi.omnime.domain.user.account;

import com.jaeychoi.omnime.support.common.DomainException;

/** 정규화하고 나면 빈 이름이거나 컬럼 길이를 넘는다. */
public class InvalidNicknameException extends DomainException {

    public InvalidNicknameException(String message) {
        super(message);
    }
}
