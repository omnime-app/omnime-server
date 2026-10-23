package com.jaeychoi.omnime.domain.admin.notice.image;

import com.jaeychoi.omnime.support.common.DomainException;

/** 10MB를 넘거나 0바이트다. */
public class NoticeImageTooLargeException extends DomainException {

    public NoticeImageTooLargeException(long sizeBytes) {
        super("Notice image too large: " + sizeBytes + " bytes");
    }
}
