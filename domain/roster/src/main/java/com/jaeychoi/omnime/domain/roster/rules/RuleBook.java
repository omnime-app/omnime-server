package com.jaeychoi.omnime.domain.roster.rules;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 규칙 한 덩어리 — 포지션·근무 시간대·필요 인원·근무 조건·짝. 근무 규칙(틀)이 이것을 들고, 근무표는 만들 때 이것을 복사해
 * 든다(틀을 고쳐도 이미 만든 근무표는 그대로).
 *
 * <p>저장은 jsonb 한 덩어리다. 늘 함께 읽고 함께 고치기 때문이다. 대신 <b>들어올 때마다 여기서 형을 검사한다</b> — 모르는 조건 종류,
 * 없는 근무·포지션을 가리키는 칸, 겹치는 열쇠를 막는다. {@link #version}은 덩어리의 모양이 바뀔 때 옮김을 가르는 판이다.
 *
 * @param positions 비어 있으면 포지션 없이 근무만 나눈다 — 그때 필요 인원·배정의 포지션은 비어 있다
 * @param swap 근무 바꾸기 묶음. 없던 덩어리를 읽으면(비면) 기본값으로 채운다 — 판 번호는 그대로다
 */
public record RuleBook(
        int version,
        List<Position> positions,
        List<ShiftType> shifts,
        List<Demand> demand,
        HolidayMode holidayMode,
        List<Condition> conditions,
        List<Pair> pairs,
        SwapRules swap) {

    /** 지금 덩어리의 판. 모양을 바꾸면 올리고, 옛 판을 읽는 길을 함께 둔다. */
    public static final int CURRENT_VERSION = 1;

    static final int MAX_POSITIONS = 10;
    static final int MAX_SHIFTS = 6;
    /** 짝 수의 상한 — 근무 규칙과 근무표가 같다. */
    public static final int MAX_PAIRS = 20;

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");

    public RuleBook {
        if (version != CURRENT_VERSION) {
            throw new InvalidRuleBookException(Reason.UNSUPPORTED_VERSION, "unsupported rule book version " + version);
        }
        positions = List.copyOf(positions == null ? List.of() : positions);
        shifts = List.copyOf(shifts == null ? List.of() : shifts);
        demand = List.copyOf(demand == null ? List.of() : demand);
        holidayMode = holidayMode == null ? HolidayMode.WEEKEND : holidayMode;
        conditions = List.copyOf(conditions == null ? ConditionType.defaults() : conditions);
        pairs = List.copyOf(pairs == null ? List.of() : pairs);
        swap = swap == null ? SwapRules.DEFAULT : swap;
        validate(positions, shifts, demand, conditions, pairs);
    }

    /** 근무 바꾸기 묶음 없이 — 기본값으로 채운다. */
    public RuleBook(
            int version,
            List<Position> positions,
            List<ShiftType> shifts,
            List<Demand> demand,
            HolidayMode holidayMode,
            List<Condition> conditions,
            List<Pair> pairs) {
        this(version, positions, shifts, demand, holidayMode, conditions, pairs, null);
    }

    /** 지금 판으로 만든다. 조건이 비어 있으면({@code null}) 기본 조건을 켠 채 시작한다. 근무 바꾸기는 기본값이다. */
    public static RuleBook of(
            List<Position> positions,
            List<ShiftType> shifts,
            List<Demand> demand,
            HolidayMode holidayMode,
            List<Condition> conditions,
            List<Pair> pairs) {
        return of(positions, shifts, demand, holidayMode, conditions, pairs, null);
    }

    /** 지금 판으로 만든다. 근무 바꾸기가 비면 기본값이다. */
    public static RuleBook of(
            List<Position> positions,
            List<ShiftType> shifts,
            List<Demand> demand,
            HolidayMode holidayMode,
            List<Condition> conditions,
            List<Pair> pairs,
            SwapRules swap) {
        return new RuleBook(CURRENT_VERSION, positions, shifts, demand, holidayMode, conditions, pairs, swap);
    }

    /** 짝만 바꾼 규칙(근무표의 짝 — 근무 멤버 번호). 형 검사를 다시 지난다. */
    public RuleBook withPairs(List<Pair> newPairs) {
        return new RuleBook(version, positions, shifts, demand, holidayMode, conditions, newPairs, swap);
    }

    private static void validate(
            List<Position> positions,
            List<ShiftType> shifts,
            List<Demand> demand,
            List<Condition> conditions,
            List<Pair> pairs) {
        if (shifts.isEmpty()) {
            throw new InvalidRuleBookException(Reason.NO_SHIFTS, "a rule book needs at least one shift");
        }
        if (shifts.size() > MAX_SHIFTS) {
            throw new InvalidRuleBookException(Reason.TOO_MANY_SHIFTS, "at most " + MAX_SHIFTS + " shifts");
        }
        if (positions.size() > MAX_POSITIONS) {
            throw new InvalidRuleBookException(Reason.TOO_MANY_POSITIONS, "at most " + MAX_POSITIONS + " positions");
        }
        if (pairs.size() > MAX_PAIRS) {
            throw new InvalidRuleBookException(Reason.TOO_MANY_PAIRS, "at most " + MAX_PAIRS + " pairs");
        }
        Set<String> ids = new HashSet<>();
        positions.forEach(position -> requireUnique(ids, position.id()));
        shifts.forEach(shift -> requireUnique(ids, shift.id()));
        Set<String> codes = new HashSet<>();
        for (ShiftType shift : shifts) {
            if (!codes.add(shift.code())) {
                throw new InvalidRuleBookException(Reason.DUPLICATE_CODE, "duplicate shift code " + shift.code());
            }
        }
        Set<String> shortNames = new HashSet<>();
        for (Position position : positions) {
            if (!shortNames.add(position.shortName())) {
                throw new InvalidRuleBookException(
                        Reason.DUPLICATE_CODE, "duplicate position short name " + position.shortName());
            }
        }
        Set<String> cells = new HashSet<>();
        for (Demand cell : demand) {
            if (shifts.stream().noneMatch(shift -> shift.id().equals(cell.shiftId()))) {
                throw new InvalidRuleBookException(Reason.UNKNOWN_SHIFT, "demand refers to an unknown shift");
            }
            requirePosition(positions, cell.positionId());
            if (!cells.add(cell.shiftId() + "/" + cell.positionId())) {
                throw new InvalidRuleBookException(Reason.DUPLICATE_DEMAND, "demand cell appears twice");
            }
        }
        Set<ConditionType> types = new HashSet<>();
        for (Condition condition : conditions) {
            if (!types.add(condition.type())) {
                throw new InvalidRuleBookException(
                        Reason.DUPLICATE_CONDITION, "condition appears twice: " + condition.type());
            }
        }
    }

    /**
     * 포지션을 가리키는 칸(필요 인원·특정 날 인원·배정)이 맞는지 본다 — 포지션이 있는 근무 규칙이면 있는 포지션이어야 하고, 없는
     * 근무 규칙이면 비어 있어야 한다.
     */
    public void requirePosition(String positionId) {
        requirePosition(positions, positionId);
    }

    private static void requirePosition(List<Position> positions, String positionId) {
        if (positions.isEmpty()) {
            if (positionId != null) {
                throw new InvalidRuleBookException(Reason.UNKNOWN_POSITION, "this rule book has no positions");
            }
            return;
        }
        if (positionId == null) {
            throw new InvalidRuleBookException(Reason.POSITION_REQUIRED, "a position is required");
        }
        if (positions.stream().noneMatch(position -> position.id().equals(positionId))) {
            throw new InvalidRuleBookException(Reason.UNKNOWN_POSITION, "unknown position " + positionId);
        }
    }

    /** @throws InvalidRuleBookException 없는 근무 시간대다 */
    public ShiftType shift(String shiftId) {
        return shifts.stream()
                .filter(shift -> shift.id().equals(shiftId))
                .findFirst()
                .orElseThrow(() -> new InvalidRuleBookException(Reason.UNKNOWN_SHIFT, "unknown shift " + shiftId));
    }

    /** 그 포지션. 비어 있는 id(포지션 없는 칸)나 없는 포지션이면 비어 있다. */
    public Optional<Position> position(String positionId) {
        return positionId == null
                ? Optional.empty()
                : positions.stream()
                        .filter(position -> position.id().equals(positionId))
                        .findFirst();
    }

    public boolean hasPositions() {
        return !positions.isEmpty();
    }

    public boolean hasNightShift() {
        return shifts.stream().anyMatch(ShiftType::night);
    }

    public Optional<Condition> condition(ConditionType type) {
        return conditions.stream().filter(condition -> condition.type() == type).findFirst();
    }

    /** 반드시 지킬 조건으로 켜져 있는지. */
    public boolean isHard(ConditionType type) {
        return condition(type).map(Condition::hard).orElse(false);
    }

    /** 반드시 지킬 조건으로 켜져 있으면 그 값. */
    public OptionalInt hardValue(ConditionType type) {
        return condition(type)
                .filter(Condition::hard)
                .filter(condition -> condition.value() != null)
                .map(condition -> OptionalInt.of(condition.value()))
                .orElse(OptionalInt.empty());
    }

    /**
     * 그날 그 근무·포지션의 기본 필요 인원(특정 날 인원은 보지 않는다). 주말은 토·일이고, 공휴일은 {@link #holidayMode}를 따른다.
     */
    public int baseDemand(LocalDate date, boolean holiday, String shiftId, String positionId) {
        boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
        if (holiday) {
            switch (holidayMode) {
                case NONE -> {
                    return 0;
                }
                case WEEKEND -> weekend = true;
                case WEEKDAY -> {}
            }
        }
        boolean useWeekend = weekend;
        return demand.stream()
                .filter(cell -> cell.shiftId().equals(shiftId) && Objects.equals(cell.positionId(), positionId))
                .mapToInt(cell -> useWeekend ? cell.weekend() : cell.weekday())
                .findFirst()
                .orElse(0);
    }

    /** 평일·주말 하루 필요 인원 합(근무 규칙 요약 줄 "하루 평일 7명 · 주말 9명"). */
    public int dailyTotal(boolean weekend) {
        return demand.stream()
                .mapToInt(cell -> weekend ? cell.weekend() : cell.weekday())
                .sum();
    }

    static void requireId(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new InvalidRuleBookException(Reason.INVALID_ID, "ids are 1-40 letters, digits, '-' or '_'");
        }
    }

    static String requireName(String name, int maxLength, String what) {
        String stripped = name == null ? "" : name.strip();
        if (stripped.isEmpty() || stripped.codePointCount(0, stripped.length()) > maxLength) {
            throw new InvalidRuleBookException(Reason.INVALID_NAME, what + " must be 1-" + maxLength + " characters");
        }
        return stripped;
    }

    private static void requireUnique(Set<String> ids, String id) {
        if (!ids.add(id)) {
            throw new InvalidRuleBookException(Reason.DUPLICATE_ID, "duplicate id " + id);
        }
    }
}
