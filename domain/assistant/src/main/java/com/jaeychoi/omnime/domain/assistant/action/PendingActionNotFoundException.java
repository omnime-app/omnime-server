package com.jaeychoi.omnime.domain.assistant.action;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 없거나, 남의 것이거나, 기다리는 시간이 지났다. 셋을 가르지 않는다. */
public class PendingActionNotFoundException extends DomainException {
    public PendingActionNotFoundException(UUID actionId) {
        super("pending action " + actionId + " not found");
    }
}
