package com.jaeychoi.omnime.domain.roster.swap;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 바꾸기 요청이 규칙에 맞지 않는다(400). 화면이 다르게 알리도록 까닭을 코드로 가른다. */
public class InvalidRosterSwapException extends DomainException {

    public enum Reason {
        /** 종류가 없다. */
        INVALID_KIND,
        /** 내 근무가 아니거나(FROM) 상대의 근무가 아니다(TO) — 게시된 근무표에 그 칸이 없다. */
        CELL_NOT_FOUND,
        /**
         * 바꿀 수 있는 상대가 아니다 — 나 자신, 지금 근무할 멤버가 아닌 사람, 모임 멤버가 아닌 사람, 차단 관계인 사람(까닭은 말하지 않는다).
         * 대신할 사람 찾기에 상대를 적었다(물을 사람은 서버가 정한다).
         */
        INVALID_TARGET,
        /** 맞교환인데 같은 날 같은 근무끼리다 — 바뀌는 것이 없다. 또는 받을 칸에 이미 같은 근무가 있다. */
        SAME_SHIFT,
        /** 넘기기 상대가 그날 다른 근무가 있다 — 넘기기가 아니라 맞교환 후보다. */
        TARGET_WORKS_THAT_DAY,
        /** 받는 사람이 그 포지션을 할 수 없다. */
        POSITION_NOT_ALLOWED,
        /** 받는 사람이 그날 "안 돼요"를 냈다. */
        MEMBER_UNAVAILABLE,
        /** 하고 싶은 말이 길다. */
        MESSAGE_TOO_LONG
    }

    private final Reason reason;

    public InvalidRosterSwapException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
