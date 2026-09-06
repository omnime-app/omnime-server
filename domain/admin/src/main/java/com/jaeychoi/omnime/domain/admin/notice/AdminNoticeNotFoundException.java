package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 공지가 없다. HTTP 404로 매핑된다. */
public class AdminNoticeNotFoundException extends DomainException {

    public AdminNoticeNotFoundException(UUID noticeId) {
        super("Notice not found: " + noticeId);
    }
}
