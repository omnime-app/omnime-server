package com.jaeychoi.omnime.domain.assistant.action;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 되돌렸다. 두 기기에서 함께 누르면 한쪽만 이긴다 — 앱은 카드를 새로 읽는다. */
public class PendingActionAlreadyUndoneException extends DomainException {

    public PendingActionAlreadyUndoneException(UUID actionId) {
        super("pending action " + actionId + " was already undone");
    }
}
