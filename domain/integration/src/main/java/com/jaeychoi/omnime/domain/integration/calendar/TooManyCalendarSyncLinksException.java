package com.jaeychoi.omnime.domain.integration.calendar;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 한 번에 다룰 수 있는 링크 수를 넘었다. 앱은 3개월 창을 한 번 대조해 바뀐 것만 올리므로 정상
 * 사용에서는 닿지 않는 수다. 상한이 있는 이유는 요청 하나가 트랜잭션 하나이기 때문이고, 나눠 보내면
 * 통과하므로 400이다.
 */
public class TooManyCalendarSyncLinksException extends DomainException {

    public TooManyCalendarSyncLinksException(int requested, int limit) {
        super("Too many calendar sync links in one request: " + requested + " (limit " + limit + ")");
    }
}
