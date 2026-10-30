package com.jaeychoi.omnime.domain.roster.solve;

import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/**
 * 풀이기가 한 덩어리로 켜고 끄는 반드시 지킬 조건 묶음 — 답이 없을 때 "함께 지킬 수 없는 조건"을 이 단위로 돌려준다(설계 5절 "조건 묶음마다
 * 가정 변수로 다시 풀어").
 *
 * @param condition {@link Kind#CONDITION}일 때 그 근무 조건
 * @param shiftId {@link Kind#DEMAND}일 때 그 근무 시간대
 * @param pairIndex {@link Kind#PAIR}일 때 근무 규칙의 짝 목록에서의 자리
 */
public record ConflictGroup(Kind kind, ConditionType condition, String shiftId, Integer pairIndex) {

    public enum Kind {
        /** 근무 규칙의 반드시 지킬 근무 조건 하나. */
        CONDITION,
        /** 멤버마다 따로 정한 한 주 최대 근무. */
        MEMBER_WEEKLY_MAX,
        /** 그 근무 시간대의 필요 인원. */
        DEMAND,
        /** 반드시 지킬 짝 하나. */
        PAIR,
        /** 바꾸지 않는 칸(직접 고친 칸·정한 칸). */
        FIXED
    }

    public static ConflictGroup condition(ConditionType type) {
        return new ConflictGroup(Kind.CONDITION, type, null, null);
    }

    public static ConflictGroup demand(String shiftId) {
        return new ConflictGroup(Kind.DEMAND, null, shiftId, null);
    }

    public static ConflictGroup pair(int index) {
        return new ConflictGroup(Kind.PAIR, null, null, index);
    }

    public static final ConflictGroup MEMBER_WEEKLY_MAX = new ConflictGroup(Kind.MEMBER_WEEKLY_MAX, null, null, null);

    public static final ConflictGroup FIXED = new ConflictGroup(Kind.FIXED, null, null, null);
}
