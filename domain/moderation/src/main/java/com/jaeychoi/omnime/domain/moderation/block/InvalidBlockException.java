package com.jaeychoi.omnime.domain.moderation.block;

import com.jaeychoi.omnime.support.common.DomainException;

/** 차단 요청이 규칙에 맞지 않는다. HTTP 400 — 나 자신({@code BLOCK_SELF})이거나 고른 정리가 시트에 없던 것이다({@code BLOCK_CHOICE_INVALID}). */
public class InvalidBlockException extends DomainException {

    public enum Reason {
        SELF,
        CHOICE_NOT_OFFERED
    }

    private final Reason reason;

    public InvalidBlockException(Reason reason) {
        super("Invalid block: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
