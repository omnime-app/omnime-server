package com.jaeychoi.omnime.domain.admin.notice.image;

import com.jaeychoi.omnime.support.common.DomainException;

/** 한 공지에 넣을 수 있는 사진 수({@link AttachNoticeImages#MAX_IMAGES_PER_NOTICE})를 넘었다. */
public class NoticeImageLimitExceededException extends DomainException {

    public NoticeImageLimitExceededException(int count, int limit) {
        super("Too many notice images: " + count + " > " + limit);
    }
}
