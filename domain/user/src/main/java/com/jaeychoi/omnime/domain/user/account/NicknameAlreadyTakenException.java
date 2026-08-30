package com.jaeychoi.omnime.domain.user.account;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다른 사용자가 이미 쓰는 닉네임이다. 저장 직전에 가로채인 경우도 여기로 온다. */
public class NicknameAlreadyTakenException extends DomainException {

    public NicknameAlreadyTakenException(Nickname nickname) {
        super("Nickname is already taken: " + nickname.value());
    }
}
