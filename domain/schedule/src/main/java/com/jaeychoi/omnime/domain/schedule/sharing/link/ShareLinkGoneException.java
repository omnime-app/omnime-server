package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 링크가 있었지만 더는 쓸 수 없다(410). 앱은 이유에 따라 "만료된 링크예요"·"공유가 중지된 링크예요"를 고른다. */
public class ShareLinkGoneException extends DomainException {

    private final Reason reason;

    public enum Reason {
        EXPIRED,
        REVOKED
    }

    public ShareLinkGoneException(UUID linkId, Reason reason) {
        super("share link " + linkId + " is " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
