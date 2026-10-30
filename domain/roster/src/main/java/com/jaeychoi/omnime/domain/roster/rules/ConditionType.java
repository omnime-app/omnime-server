package com.jaeychoi.omnime.domain.roster.rules;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 조건의 종류. 근무 규칙은 {@code {type, value, hard}} 목록이라 조건을 더할 때 표를 바꾸지 않는다 — 대신 <b>여기 없는 종류는
 * 받지 않는다</b>. 조건 하나 = {@code RosterRules}의 검사 하나다(풀이기가 붙으면 제약 하나가 짝으로 더해진다).
 *
 * <p>기본값은 화면 기획(근무 규칙 › 근무 조건)의 값이고, 야간 넷은 복지부 권고값이다(Q6-1).
 */
public enum ConditionType {
    WEEKLY_MAX_DAYS(Category.PERSON, Unit.DAYS, 5, 1, 7, Hardness.EITHER),
    WEEKLY_MIN_DAYS(Category.PERSON, Unit.DAYS, 2, 0, 7, Hardness.EITHER),
    MAX_CONSECUTIVE_DAYS(Category.PERSON, Unit.DAYS, 5, 1, 62, Hardness.EITHER),
    MIN_REST_HOURS(Category.PERSON, Unit.HOURS, 11, 0, 48, Hardness.EITHER),
    WEEKLY_MAX_HOURS(Category.PERSON, Unit.HOURS, 52, 1, 168, Hardness.EITHER),
    MAX_CONSECUTIVE_NIGHTS(Category.NIGHT, Unit.DAYS, 3, 1, 62, Hardness.EITHER),
    /** 야간을 이틀 이상 이어 한 뒤 다음 근무까지 쉬는 시간. */
    REST_AFTER_NIGHTS(Category.NIGHT, Unit.HOURS, 48, 0, 168, Hardness.EITHER),
    /** 한 달(달력의 달) 최대 야간 일수. */
    MONTHLY_MAX_NIGHTS(Category.NIGHT, Unit.DAYS, 14, 0, 31, Hardness.EITHER),
    /** 야간 → 휴무 → 데이(정오 전에 시작하는 야간 아닌 근무) 금지. */
    NO_NIGHT_OFF_DAY(Category.NIGHT, Unit.NONE, null, 0, 0, Hardness.EITHER),
    ONE_SHIFT_PER_DAY(Category.TEAM, Unit.NONE, null, 0, 0, Hardness.HARD_ONLY),
    /** 마감(가장 늦게 끝나는 근무) 다음 날 오픈(가장 일찍 시작하는 근무) 금지. */
    NO_CLOSE_THEN_OPEN(Category.TEAM, Unit.NONE, null, 0, 0, Hardness.HARD_ONLY),
    EVEN_WEEKENDS(Category.TEAM, Unit.NONE, null, 0, 0, Hardness.SOFT_ONLY),
    EVEN_COUNTS(Category.TEAM, Unit.NONE, null, 0, 0, Hardness.SOFT_ONLY),
    /** 지난 근무표의 주말·공휴일·야간 횟수를 이어서 고르게. */
    CARRY_OVER_COUNTS(Category.TEAM, Unit.NONE, null, 0, 0, Hardness.SOFT_ONLY),
    /** 한 사람이 한 근무표에 낼 수 있는 "휴무 희망" 수. */
    MAX_OFF_WISHES(Category.REQUEST, Unit.DAYS, 4, 0, 62, Hardness.HARD_ONLY),
    /** 한 사람이 한 근무표에 낼 수 있는 "안 돼요" 수. 값이 비면 기간의 절반이다(Q5). */
    MAX_UNAVAILABLE(Category.REQUEST, Unit.DAYS, null, 0, 62, Hardness.HARD_ONLY);

    public enum Category {
        PERSON,
        NIGHT,
        TEAM,
        REQUEST
    }

    /** 값의 뜻. {@link #NONE}이면 켜져 있는 것만으로 뜻이 있고 값은 비어 있다. */
    public enum Unit {
        DAYS,
        HOURS,
        NONE
    }

    /** 반드시/되도록을 고를 수 있는지. "고르게"는 점수라 반드시가 될 수 없고, 신청 상한은 받을 때 막는 것이라 늘 반드시다. */
    public enum Hardness {
        EITHER,
        HARD_ONLY,
        SOFT_ONLY
    }

    private final Category category;
    private final Unit unit;
    private final Integer defaultValue;
    private final int min;
    private final int max;
    private final Hardness hardness;

    ConditionType(Category category, Unit unit, Integer defaultValue, int min, int max, Hardness hardness) {
        this.category = category;
        this.unit = unit;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.hardness = hardness;
    }

    public Category category() {
        return category;
    }

    public Unit unit() {
        return unit;
    }

    public Hardness hardness() {
        return hardness;
    }

    /** 받는 값의 아래 끝. */
    public int min() {
        return min;
    }

    /** 받는 값의 위 끝. */
    public int max() {
        return max;
    }

    /**
     * 이름으로 찾는다. <b>모르는 종류는 받지 않는다</b> — 조용히 버리면 모임장이 켠 조건이 아무 일도 하지 않는다.
     *
     * @throws InvalidRuleBookException 모르는 종류다
     */
    public static ConditionType parse(String name) {
        return Arrays.stream(values())
                .filter(type -> type.name().equals(name))
                .findFirst()
                .orElseThrow(() ->
                        new InvalidRuleBookException(Reason.UNKNOWN_CONDITION, "unknown condition type: " + name));
    }

    /** 이 종류가 받아들이는 값. 범위 밖이면 던진다. 값이 없는 종류는 무엇을 줘도 비운다. */
    Optional<Integer> accepted(Integer value) {
        if (unit == Unit.NONE) {
            return Optional.empty();
        }
        if (value == null) {
            if (this == MAX_UNAVAILABLE) {
                return Optional.empty();
            }
            throw new InvalidRuleBookException(Reason.CONDITION_VALUE_OUT_OF_RANGE, name() + " needs a value");
        }
        if (value < min || value > max) {
            throw new InvalidRuleBookException(
                    Reason.CONDITION_VALUE_OUT_OF_RANGE, name() + " must be between " + min + " and " + max);
        }
        return Optional.of(value);
    }

    /** 새 근무 규칙이 켜 둔 채 시작하는 조건 — 모든 종류를 기본값으로. */
    public static List<Condition> defaults() {
        return Arrays.stream(values())
                .map(type -> new Condition(type, type.defaultValue, type.hardness != Hardness.SOFT_ONLY))
                .toList();
    }
}
