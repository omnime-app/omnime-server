package com.jaeychoi.omnime.domain.assistant.action;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 되돌릴 수 없는 카드 — 바로 한 일이 아니거나(사람이 눌러 실행한 카드), 되돌리는 길이 없는 일(메모 지우기)이다. */
public class PendingActionNotUndoableException extends DomainException {

    public PendingActionNotUndoableException(UUID actionId) {
        super("pending action " + actionId + " cannot be undone");
    }
}
