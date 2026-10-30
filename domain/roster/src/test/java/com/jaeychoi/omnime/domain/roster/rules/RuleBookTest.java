package com.jaeychoi.omnime.domain.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/** 근무 규칙 덩어리의 형 검사 — jsonb 한 덩어리라 표가 막아 주지 않는 것을 코드가 막는다. */
class RuleBookTest {

    @Test
    void startsWithEveryConditionAtItsDefaultWhenNoneAreGiven() {
        RuleBook book = RosterFixtures.cafe();

        assertThat(book.version()).isEqualTo(RuleBook.CURRENT_VERSION);
        assertThat(book.conditions()).hasSize(ConditionType.values().length);
        assertThat(book.hardValue(ConditionType.WEEKLY_MAX_DAYS)).hasValue(5);
        assertThat(book.hardValue(ConditionType.MAX_CONSECUTIVE_DAYS)).hasValue(5);
        assertThat(book.hardValue(ConditionType.MIN_REST_HOURS)).hasValue(11);
        assertThat(book.hardValue(ConditionType.WEEKLY_MAX_HOURS)).hasValue(52);
        assertThat(book.hardValue(ConditionType.MAX_CONSECUTIVE_NIGHTS)).hasValue(3);
        assertThat(book.hardValue(ConditionType.REST_AFTER_NIGHTS)).hasValue(48);
        assertThat(book.hardValue(ConditionType.MONTHLY_MAX_NIGHTS)).hasValue(14);
        assertThat(book.hardValue(ConditionType.MAX_OFF_WISHES)).hasValue(4);
        assertThat(book.condition(ConditionType.MAX_UNAVAILABLE).orElseThrow().value())
                .as("비어 있으면 기간의 절반")
                .isNull();
        assertThat(book.isHard(ConditionType.ONE_SHIFT_PER_DAY)).isTrue();
        assertThat(book.condition(ConditionType.EVEN_WEEKENDS).orElseThrow().hard())
                .isFalse();
        assertThat(book.holidayMode()).isEqualTo(HolidayMode.WEEKEND);
    }

    @Test
    void swappingDefaultsToOnWithOwnerApprovalUntil24HoursBefore() {
        RuleBook book = RosterFixtures.cafe();

        assertThat(book.swap()).isEqualTo(SwapRules.DEFAULT);
        assertThat(book.swap().enabled()).isTrue();
        assertThat(book.swap().ownerApproval()).isTrue();
        assertThat(book.swap().lockHours()).isEqualTo(24);
        assertThat(new RuleBook(1, null, RosterFixtures.shifts(), null, null, null, null, null).swap())
                .as("묶음이 없던 덩어리는 기본값으로 읽는다")
                .isEqualTo(SwapRules.DEFAULT);
    }

    @Test
    void swapLockHoursStayWithinAWeek() {
        assertThat(new SwapRules(false, false, 0).lockHours()).isZero();
        assertThat(new SwapRules(true, true, SwapRules.MAX_LOCK_HOURS).lockHours())
                .isEqualTo(168);
        for (int hours : new int[] {-1, SwapRules.MAX_LOCK_HOURS + 1}) {
            assertThatThrownBy(() -> new SwapRules(true, true, hours))
                    .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                            .isEqualTo(Reason.SWAP_LOCK_HOURS_OUT_OF_RANGE));
        }
    }

    @Test
    void anEmptyConditionListMeansEveryConditionIsOff() {
        RuleBook book = RosterFixtures.cafe(List.of(), List.of());

        assertThat(book.conditions()).isEmpty();
        assertThat(book.isHard(ConditionType.ONE_SHIFT_PER_DAY)).isFalse();
    }

    @Test
    void rejectsAnUnknownConditionType() {
        assertThatThrownBy(() -> ConditionType.parse("NO_MONDAYS"))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.UNKNOWN_CONDITION));
    }

    @Test
    void rejectsValuesOutsideAConditionsRangeAndTheWrongHardness() {
        assertThatThrownBy(() -> new Condition(ConditionType.WEEKLY_MAX_DAYS, 8, true))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.CONDITION_VALUE_OUT_OF_RANGE));
        assertThatThrownBy(() -> new Condition(ConditionType.MIN_REST_HOURS, null, true))
                .isInstanceOf(InvalidRuleBookException.class);
        assertThatThrownBy(() -> new Condition(ConditionType.EVEN_COUNTS, null, true))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.CONDITION_HARDNESS_NOT_ALLOWED));
        assertThat(new Condition(ConditionType.ONE_SHIFT_PER_DAY, 3, true).value())
                .as("값이 없는 조건은 값을 버린다")
                .isNull();
    }

    @Test
    void rejectsTheSameConditionTwice() {
        List<Condition> twice = List.of(
                new Condition(ConditionType.WEEKLY_MAX_DAYS, 5, true),
                new Condition(ConditionType.WEEKLY_MAX_DAYS, 4, true));

        assertThatThrownBy(() -> RosterFixtures.cafe(twice, List.of()))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_CONDITION));
    }

    @Test
    void decidesNightFromTheClockWhenNotGiven() {
        assertThat(shift(LocalTime.of(22, 0), LocalTime.of(7, 0), null).night()).isTrue();
        assertThat(shift(LocalTime.of(0, 0), LocalTime.of(8, 0), null).night()).isTrue();
        assertThat(shift(LocalTime.of(15, 0), LocalTime.of(23, 0), null).night())
                .as("마감이 22시에 한 시간 걸치는 것으로는 야간이 아니다")
                .isFalse();
        assertThat(shift(LocalTime.of(7, 0), LocalTime.of(15, 0), true).night())
                .as("모임장이 켠 값이 이긴다")
                .isTrue();
        assertThat(shift(LocalTime.of(22, 0), LocalTime.of(7, 0), false).night())
                .isFalse();
    }

    @Test
    void endBeforeStartEndsTheNextDay() {
        ShiftType night = shift(LocalTime.of(22, 0), LocalTime.of(7, 0), null);

        assertThat(night.lengthMinutes()).isEqualTo(9 * 60);
        assertThat(night.workedMinutes()).as("휴게 없음").isEqualTo(9 * 60);
        assertThat(night.endOn(LocalDate.of(2026, 12, 1)))
                .isEqualTo(LocalDate.of(2026, 12, 2).atTime(7, 0));
    }

    @Test
    void rejectsAZeroLengthShiftAndABreakAsLongAsTheShift() {
        assertThatThrownBy(() -> shift(LocalTime.of(9, 0), LocalTime.of(9, 0), null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.INVALID_TIME));
        assertThatThrownBy(() -> ShiftType.of("s", "짧은", "S", LocalTime.of(9, 0), LocalTime.of(10, 0), 60, null, null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.INVALID_BREAK));
    }

    @Test
    void demandMustPointAtKnownShiftsAndPositions() {
        assertThatThrownBy(() -> RuleBook.of(
                        RosterFixtures.positions(),
                        RosterFixtures.shifts(),
                        List.of(new Demand("lunch", RosterFixtures.BARISTA, 1, 1)),
                        null,
                        null,
                        null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.UNKNOWN_SHIFT));
        assertThatThrownBy(() -> RuleBook.of(
                        RosterFixtures.positions(),
                        RosterFixtures.shifts(),
                        List.of(new Demand(RosterFixtures.OPEN, null, 1, 1)),
                        null,
                        null,
                        null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.POSITION_REQUIRED));
        assertThatThrownBy(() -> RuleBook.of(
                        List.of(),
                        RosterFixtures.shifts(),
                        List.of(new Demand(RosterFixtures.OPEN, "cook", 1, 1)),
                        null,
                        null,
                        null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.UNKNOWN_POSITION));
    }

    @Test
    void rejectsDuplicateIdsAndCodes() {
        List<ShiftType> sameCode = List.of(shift("a", "D"), shift("b", "D"));
        List<ShiftType> sameId = List.of(shift("a", "D"), shift("a", "E"));

        assertThatThrownBy(() -> RuleBook.of(List.of(), sameCode, List.of(), null, null, null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_CODE));
        assertThatThrownBy(() -> RuleBook.of(List.of(), sameId, List.of(), null, null, null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_ID));
        assertThatThrownBy(() -> RuleBook.of(List.of(), List.of(), List.of(), null, null, null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NO_SHIFTS));
    }

    @Test
    void rejectsAnUnknownVersion() {
        assertThatThrownBy(() -> new RuleBook(2, List.of(), RosterFixtures.shifts(), List.of(), null, null, null))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.UNSUPPORTED_VERSION));
    }

    @Test
    void aPairNeedsTwoDifferentPeopleAndAnOrderedRange() {
        UUID one = UUID.randomUUID();

        assertThatThrownBy(() -> new Pair(PairKind.TOGETHER, one, one, null, null, true))
                .isInstanceOf(InvalidRuleBookException.class);
        assertThatThrownBy(() -> new Pair(
                        PairKind.APART,
                        one,
                        UUID.randomUUID(),
                        LocalDate.of(2026, 12, 14),
                        LocalDate.of(2026, 12, 1),
                        true))
                .isInstanceOf(InvalidRuleBookException.class);
    }

    @Test
    void picksWeekdayWeekendOrHolidayCountsForTheBaseDemand() {
        LocalDate wednesday = LocalDate.of(2026, 12, 2);
        LocalDate saturday = LocalDate.of(2026, 12, 5);

        RuleBook weekend = RosterFixtures.cafe(HolidayMode.WEEKEND);
        RuleBook weekday = RosterFixtures.cafe(HolidayMode.WEEKDAY);
        RuleBook none = RosterFixtures.cafe(HolidayMode.NONE);

        assertThat(weekend.baseDemand(wednesday, false, RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .isEqualTo(1);
        assertThat(weekend.baseDemand(saturday, false, RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .isEqualTo(2);
        assertThat(weekend.baseDemand(wednesday, true, RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .isEqualTo(2);
        assertThat(weekday.baseDemand(wednesday, true, RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .isEqualTo(1);
        assertThat(none.baseDemand(saturday, true, RosterFixtures.OPEN, RosterFixtures.BARISTA))
                .isZero();
        assertThat(weekend.dailyTotal(false)).isEqualTo(5);
        assertThat(weekend.dailyTotal(true)).isEqualTo(7);
    }

    private static ShiftType shift(LocalTime start, LocalTime end, Boolean night) {
        return ShiftType.of("s", "근무", "S", start, end, 0, night, null);
    }

    private static ShiftType shift(String id, String code) {
        return ShiftType.of(id, "근무", code, LocalTime.of(9, 0), LocalTime.of(18, 0), 60, null, null);
    }
}
