package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 바꿀 것을 하나도 주지 않은 수정. 값을 채우면 통과하므로 HTTP 400이다. */
public class NoticeEditIsEmptyException extends DomainException {

    public NoticeEditIsEmptyException(UUID noticeId) {
        super("Notice edit has no field to change: " + noticeId);
    }
}
