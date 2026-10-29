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
        /** 신청 받기 흐름은 아직 없다. */
        REQUESTS_NOT_AVAILABLE,
        /** 다듬기(EDITING)나 게시 뒤 편집에서만 게시한다. */
        NOT_PUBLISHABLE,
        /** 아직 게시하지 않았다 — 게시된 표·오늘 근무·내 근무는 없다. */
        NOT_PUBLISHED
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
