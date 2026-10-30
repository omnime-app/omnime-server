package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무표의 지금 상태에서는 할 수 없는 일이다(409). 예: 다듬기 전에 칸을 칠하기, 신청 받기 근무표를 시작하기. */
public class RosterStateException extends DomainException {

    public enum Reason {
        /** 다듬기(EDITING)에서만 칸을 바꾼다. */
        NOT_EDITING,
        /** 만드는 중·다듬기에서만 멤버·특정 날 인원을 바꾼다. */
        NOT_CHANGEABLE,
        /** 신청 받기 근무표는 다듬기를 바로 시작하지 않는다 — 신청 받기 시작(open-requests)과 닫기를 지난다. */
        REQUESTS_NOT_AVAILABLE,
        /** 다듬기(EDITING)나 게시 뒤 편집에서만 게시한다. */
        NOT_PUBLISHABLE,
        /** 아직 게시하지 않았다 — 게시된 표·오늘 근무·내 근무는 없다. */
        NOT_PUBLISHED,
        /** 직접 배정 근무표에는 신청이 없다. */
        NOT_REQUESTS_MODE,
        /** 신청 받는 중(REQUESTING)이 아니다 — 신청 받기 시작은 만드는 중에서만, 닫기·다시 알리기는 받는 중에서만. */
        NOT_REQUESTING,
        /** 신청이 마감됐다 — 받는 중이 아니거나 마감 시각이 지났다. */
        REQUESTS_CLOSED,
        /** 물어보기가 이미 답했거나 닫혔다. */
        ASK_CLOSED
    }

    private final Reason reason;

    public RosterStateException(UUID rosterId, RosterStatus status, Reason reason) {
        super("roster " + rosterId + " is " + status + ": " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
