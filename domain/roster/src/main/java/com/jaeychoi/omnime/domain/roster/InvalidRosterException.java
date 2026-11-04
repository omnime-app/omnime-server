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
        UNKNOWN_POSITION,
        /** 신청 마감이 없거나, 지금보다 앞이거나, 근무표 첫날 0시보다 뒤다. */
        INVALID_DEADLINE,
        /** 휴무 희망이 근무 규칙의 상한보다 많다. */
        TOO_MANY_OFF_WISHES,
        /** 안 돼요가 상한보다 많다. */
        TOO_MANY_UNAVAILABLE,
        /** 원하는 근무 수가 0~기간 일수 밖이다. */
        INVALID_DESIRED_SHIFT_COUNT,
        /** 신청의 하고 싶은 말이 길다. */
        REQUEST_NOTE_TOO_LONG,
        /** 신청 한 날에 표시가 없다. */
        INVALID_REQUEST,
        /** 그 멤버가 그날 "안 돼요"를 냈다 — 조건 무시하고 추가(forced)로도 넣지 않는다. 그 칸은 물어보기 수락으로만 채운다. */
        MEMBER_UNAVAILABLE,
        /** WHAT_IF로 풀 조건이 반드시 지킬 조건으로 켜져 있지 않다. */
        INVALID_RELAX,
        /** 계산 요청이 맞지 않는다 — 종류가 비었거나 시간 상한이 범위 밖이다. */
        INVALID_SOLVE_REQUEST,
        /** 고르기 카드(Omni)에서 서버가 낸 보기가 아닌 것을 골랐다. */
        INVALID_CHOICE,
        /** 임시 멤버 이름이 비었다. */
        GUEST_NAME_BLANK,
        /** 임시 멤버 이름이 20자를 넘는다. */
        GUEST_NAME_TOO_LONG,
        /** 같은 근무표에 같은 이름의 임시 멤버가 있다(회원 멤버와 같은 이름은 된다). */
        DUPLICATE_GUEST_NAME,
        /** 임시 멤버에게만 하는 일(대신 입력·임시 멤버 고치기·회원으로 전환)인데 임시 멤버가 아니다. */
        NOT_GUEST,
        /** 회원으로 전환할 사람이 이미 이 근무표에 있다(빠진 줄 포함) — 두 줄의 칸이 겹칠 수 있다. */
        ALREADY_ROSTER_MEMBER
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
