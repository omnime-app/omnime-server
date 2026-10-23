package com.jaeychoi.omnime.domain.admin.notice.image;

import com.jaeychoi.omnime.support.common.DomainException;

/** 우리 사진이지만 쓸 수 없다 — 다 올리지 않았거나, 다른 공지에 묶였거나, 이미 정리됐다. */
public class NoticeImageUnavailableException extends DomainException {

    public NoticeImageUnavailableException(String url) {
        super("Notice image is not available: " + url);
    }
}
