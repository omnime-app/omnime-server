package com.jaeychoi.omnime.domain.appversion;

import com.jaeychoi.omnime.support.common.DomainException;

/** 버전 모양이 틀렸거나 최소가 최신보다 높다. */
public class InvalidAppVersionPolicyException extends DomainException {

    public InvalidAppVersionPolicyException(String platform, String reason) {
        super("Invalid app version policy for " + platform + ": " + reason);
    }
}
