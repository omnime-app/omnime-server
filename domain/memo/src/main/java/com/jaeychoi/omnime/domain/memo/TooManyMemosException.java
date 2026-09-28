package com.jaeychoi.omnime.domain.memo;

import com.jaeychoi.omnime.support.common.DomainException;

/** 한 번에 보낼 수 있는 메모 수(요금제의 메모 수)를 넘겨 골랐다. 앱이 고르는 화면에서 막으므로 요청을 고치면 된다 — 400이다. */
public class TooManyMemosException extends DomainException {

    public TooManyMemosException(int count, int limit) {
        super("Too many memos in one request: " + count + " > " + limit);
    }
}
