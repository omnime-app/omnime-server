package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 끄기 요청 하나에 실을 수 있는 옛 가져온 일정 수를 넘었다. 끄기는 한 트랜잭션이라 상한이 있고, 앱이 가려내는 범위(오늘 앞뒤
 * 2년)에서는 닿지 않는 수다. 요청을 고쳐 다시 보내면 되는 일이라 400이다.
 */
public class TooManyImportedSchedulesException extends DomainException {

    public TooManyImportedSchedulesException(int requested, int limit) {
        super("Too many imported schedule ids in one disconnect request: " + requested + " (limit " + limit + ")");
    }
}
