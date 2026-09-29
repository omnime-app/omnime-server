package com.jaeychoi.omnime.domain.memo;

import com.jaeychoi.omnime.support.common.DomainException;

/** 앞뒤 공백을 걷어 내면 남는 글이 없다. 요청 자체가 비어 있는 것이라 400이다. */
public class BlankMemoTextException extends DomainException {

    public BlankMemoTextException() {
        super("Memo text must not be blank");
    }
}
