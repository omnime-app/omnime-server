package com.jaeychoi.omnime.domain.assistant.action;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 확인했거나 거절한 일. 앱은 카드를 새로 읽는다. */
public class PendingActionDecidedException extends DomainException {
    public PendingActionDecidedException(UUID actionId, PendingAction.Status status) {
        super("pending action " + actionId + " is already " + status);
    }
}
