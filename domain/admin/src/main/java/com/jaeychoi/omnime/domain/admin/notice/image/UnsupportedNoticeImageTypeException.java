package com.jaeychoi.omnime.domain.admin.notice.image;

import com.jaeychoi.omnime.support.common.DomainException;

/** JPEG·PNG·WebP가 아니다. HEIC는 관리자 페이지가 올리기 전에 바꾼다. */
public class UnsupportedNoticeImageTypeException extends DomainException {

    public UnsupportedNoticeImageTypeException(String mimeType) {
        super("Unsupported notice image type: " + mimeType);
    }
}
