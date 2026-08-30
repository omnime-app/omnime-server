package com.jaeychoi.omnime.domain.user.auth.exception;

import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.support.common.DomainException;

/** 같은 소셜 신원으로 이미 가입돼 있다. 가입 요청이 동시에 두 번 들어온 경우다. */
public class SocialIdentityAlreadyRegisteredException extends DomainException {

    public SocialIdentityAlreadyRegisteredException(SocialProvider provider) {
        super("Social identity is already registered: " + provider);
    }
}
