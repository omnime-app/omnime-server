package com.jaeychoi.omnime.domain.appversion;

import com.jaeychoi.omnime.support.common.DomainException;

/** 정책이 없는 플랫폼. 행은 마이그레이션이 만든다 — 콘솔은 고치기만 한다. */
public class AppVersionPolicyNotFoundException extends DomainException {

    public AppVersionPolicyNotFoundException(String platform) {
        super("No app version policy for platform: " + platform);
    }
}
