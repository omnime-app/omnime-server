package com.jaeychoi.omnime.domain.schedule.sharing.link;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 링크가 없다(404). 일정이 지워지면 링크도 함께 지워져 여기로 온다. */
public class ShareLinkNotFoundException extends DomainException {

    public ShareLinkNotFoundException() {
        super("share link not found");
    }
}
