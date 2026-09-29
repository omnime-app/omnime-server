package com.jaeychoi.omnime.domain.memo;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다른 사용자의 메모를 가리킨 경우도 이것이다. 존재 여부를 알려 주지 않는다. */
public class MemoNotFoundException extends DomainException {

    public MemoNotFoundException(UUID id) {
        super("Memo not found: " + id);
    }
}
