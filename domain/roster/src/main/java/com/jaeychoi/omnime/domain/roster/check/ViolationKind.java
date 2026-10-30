package com.jaeychoi.omnime.domain.roster.check;

import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/**
 * 경고가 되는 어김의 종류 — 반드시 지킬 근무 조건, 짝, 할 수 없는 포지션에 넣은 칸. 끝의 둘은 경고가 아니라 칸 후보의 까닭으로만 쓴다:
 * {@link #UNAVAILABLE}은 넣을 수 없음(CANNOT)의 까닭, {@link #OFF_WISH}는 조건 무시하고 추가의 까닭이다.
 */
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
    POSITION_NOT_ALLOWED,
    /** 그날 "안 돼요"를 냈다 — 칸 후보의 CANNOT 까닭. 칠할 수 없어(물어보기 수락만) 경고로는 나오지 않는다. */
    UNAVAILABLE,
    /** 휴무 희망을 낸 날 — 경고가 아니라 칸 후보의 까닭뿐이다. */
    OFF_WISH;

    static ViolationKind of(ConditionType type) {
        return valueOf(type.name());
    }
}
