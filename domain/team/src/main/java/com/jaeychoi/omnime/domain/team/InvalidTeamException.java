package com.jaeychoi.omnime.domain.team;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모임 칸이나 요청이 규칙에 맞지 않는다(400). */
public class InvalidTeamException extends DomainException {

    private final Reason reason;

    public enum Reason {
        NAME_BLANK,
        NAME_TOO_LONG,
        DESCRIPTION_TOO_LONG,
        COLOR_INVALID,
        /** 끝나는 날과 끝나면 중 하나만 있다. */
        END_INCOMPLETE,
        /** 끝나는 날이 지금이거나 이미 지났다. */
        ENDS_IN_PAST,
        /** 모임장 자신을 내보내거나 모임장을 넘겨받을 사람으로 골랐다. */
        TARGET_IS_OWNER
    }

    public InvalidTeamException(Reason reason) {
        super("invalid team request: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
