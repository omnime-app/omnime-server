package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 사진이 없다. 올릴 자리를 받지 않았거나 정리 작업이 이미 지웠다. HTTP 404. */
public class NoticeImageNotFoundException extends DomainException {

    public NoticeImageNotFoundException(UUID imageId) {
        super("Notice image not found: " + imageId);
    }
}
