package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import com.jaeychoi.omnime.support.common.DomainException;

/** 짝 목록의 페이지 요청이 규칙을 벗어났다 — 한 장의 크기가 범위 밖이거나, 커서가 우리가 준 모양이 아니다. */
public class InvalidSyncedSchedulePairPageException extends DomainException {

    public InvalidSyncedSchedulePairPageException(String message) {
        super(message);
    }

    public InvalidSyncedSchedulePairPageException(String message, Throwable cause) {
        super(message, cause);
    }
}
