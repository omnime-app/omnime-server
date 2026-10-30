package com.jaeychoi.omnime.domain.roster;

import java.util.Optional;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무표 요청이 규칙에 맞지 않는다(400). 화면이 칸마다 다르게 알리도록 까닭을 코드로 가른다. */
public class InvalidRosterException extends DomainException {

    public enum Reason {
        TITLE_BLANK,
        TITLE_TOO_LONG,
        NAME_BLANK,
        NAME_TOO_LONG,
        PERIOD_ORDER,
        PERIOD_TOO_LONG,
        /** 근무할 멤버가 상한보다 많다(S7). */
        MEMBER_LIMIT,
        /** 근무할 멤버 × 기간 일수가 상한보다 많다(S7). */
        MEMBER_DAYS_LIMIT,
        NOT_TEAM_MEMBER,
        DUPLICATE_MEMBER,
        NOT_ROSTER_MEMBER,
        INVALID_WEEKLY_MAX,
        DATE_OUTSIDE_PERIOD,
        INVALID_COUNT,
        DUPLICATE_CELL,
        POSITION_NOT_ALLOWED,
        REQUEST_DEADLINE_NOT_ALLOWED,
        TOO_MANY_CHANGES,
        /** 처음 게시에는 시간대가 있어야 한다. */
        TIMEZONE_REQUIRED,
        /** 모르는 시간대다. */
        INVALID_TIMEZONE,
        LOCATION_TOO_LONG,
        NOTES_TOO_LONG,
        INVALID_REMINDER,
        /** 근무표의 근무 규칙에 없는 근무 시간대다. */
        UNKNOWN_SHIFT,
        /** 근무표의 근무 규칙에 없는 포지션이거나, 포지션이 있어야 하는데 없다(없어야 하는데 있다). */
        UNKNOWN_POSITION
    }

    private final Reason reason;
    private final Integer limit;

    public InvalidRosterException(Reason reason, String message) {
        this(reason, message, null);
    }

    /** @param limit 넘은 상한 — 화면 문구가 숫자를 말한다 */
    public InvalidRosterException(Reason reason, String message, Integer limit) {
        super(message);
        this.reason = reason;
        this.limit = limit;
    }

    public Reason reason() {
        return reason;
    }

    public Optional<Integer> limit() {
        return Optional.ofNullable(limit);
    }
}
