package com.jaeychoi.omnime.domain.notice;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** id가 없거나, 있지만 아직 발행되지 않은 공지를 상세로 조회한 경우다. 둘을 구분해서 노출하지 않는다. */
public class NoticeNotFoundException extends DomainException {

    public NoticeNotFoundException(UUID noticeId) {
        super("Notice not found: " + noticeId);
    }
}
