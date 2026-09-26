package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Duration;

import com.jaeychoi.omnime.support.common.DomainException;

/** 고를 수 없는 링크 기간이다(400). 고를 수 있는 기간은 공유 화면 응답의 한도에 있다. */
public class ShareLinkDurationNotAllowedException extends DomainException {

    public ShareLinkDurationNotAllowedException(Duration duration) {
        super("share link duration is not allowed: " + duration);
    }
}
