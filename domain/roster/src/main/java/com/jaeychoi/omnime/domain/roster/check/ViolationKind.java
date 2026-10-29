package com.jaeychoi.omnime.domain.roster.check;

import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/** 경고가 되는 어김의 종류 — 반드시 지킬 근무 조건, 짝, 그리고 할 수 없는 포지션에 넣은 칸. */
public enum ViolationKind {
    WEEKLY_MAX_DAYS,
    WEEKLY_MIN_DAYS,
    MAX_CONSECUTIVE_DAYS,
    MIN_REST_HOURS,
    WEEKLY_MAX_HOURS,
    MAX_CONSECUTIVE_NIGHTS,
    REST_AFTER_NIGHTS,
    MONTHLY_MAX_NIGHTS,
    NO_NIGHT_OFF_DAY,
    ONE_SHIFT_PER_DAY,
    NO_CLOSE_THEN_OPEN,
    PAIR_TOGETHER,
    PAIR_APART,
    /** 멤버가 할 수 없는 포지션에 든 칸 — 멤버의 포지션을 나중에 바꾸면 생긴다. */
    POSITION_NOT_ALLOWED;

    static ViolationKind of(ConditionType type) {
        return valueOf(type.name());
    }
}
