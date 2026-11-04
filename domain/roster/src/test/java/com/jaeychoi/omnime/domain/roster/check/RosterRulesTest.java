package com.jaeychoi.omnime.domain.roster.check;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.NIGHT;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/** 다듬기 경고·칸 후보·사전 점검. 근무표는 2026-12-07(월)~13(일) 한 주, 카페 근무 규칙이다. */
class RosterRulesTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 7);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate SUN = MON.plusDays(6);

    private static final UUID HAEUN = UUID.randomUUID();
    private static final UUID MINJI = UUID.randomUUID();
    private static final UUID SEOYEON = UUID.randomUUID();
    private static final UUID JIHOON = UUID.randomUUID();
    private static final UUID DOYUN = UUID.randomUUID();

    private static final List<RosterMember> MEMBERS = List.of(
            member(HAEUN, BARISTA),
            member(MINJI, BARISTA),
            member(SEOYEON, CASHIER),
            member(JIHOON, BARISTA),
            member(DOYUN, BARISTA));

    // ---- 부족 ----

    @Test
    void reportsEveryUnfilledCellAgainstTheDayDemand() {
        RosterCheck check =
                rules(RosterFixtures.cafe(), List.of(), List.of(), Set.of()).check();

        assertThat(check.shortages())
                .filteredOn(shortage -> shortage.date().equals(WED))
                .hasSize(5);
        assertThat(check.shortages())
                .filteredOn(shortage -> shortage.date().equals(SUN)
                        && shortage.shiftId().equals(OPEN)
                        && BARISTA.equals(shortage.positionId()))
                .singleElement()
                .satisfies(shortage -> assertThat(shortage.required()).isEqualTo(2));
    }

    @Test
    void aFilledCellIsNoLongerShort() {
        List<RosterAssignment> cells = List.of(cell(MINJI, WED, OPEN, BARISTA));

        RosterCheck check =
                rules(RosterFixtures.cafe(), cells, List.of(), Set.of()).check();

        assertThat(check.shortages())
                .noneMatch(shortage -> shortage.date().equals(WED)
                        && shortage.shiftId().equals(OPEN)
                        && BARISTA.equals(shortage.positionId()));
    }

    @Test
    void aDayDemandOverridesTheRuleBookForThatCellOnly() {
        List<DayDemand> overrides =
                List.of(new DayDemand(WED, OPEN, BARISTA, 0), new DayDemand(WED, CLOSE, BARISTA, 3));

        RosterCheck check =
                rules(RosterFixtures.cafe(), List.of(), overrides, Set.of()).check();

        assertThat(check.shortages())
                .filteredOn(shortage -> shortage.date().equals(WED))
                .extracting(Shortage::shiftId, Shortage::positionId, Shortage::required)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(OPEN, CASHIER, 1),
                        org.assertj.core.groups.Tuple.tuple(CLOSE, BARISTA, 3),
                        org.assertj.core.groups.Tuple.tuple(CLOSE, CASHIER, 1),
                        org.assertj.core.groups.Tuple.tuple(NIGHT, BARISTA, 1));
    }

    @Test
    void aHolidayFollowsTheHolidayMode() {
        Set<LocalDate> holidays = Set.of(WED);

        assertThat(requiredOpenBaristaOn(WED, RosterFixtures.cafe(HolidayMode.WEEKEND), holidays))
                .isEqualTo(2);
        assertThat(requiredOpenBaristaOn(WED, RosterFixtures.cafe(HolidayMode.WEEKDAY), holidays))
                .isEqualTo(1);
        assertThat(requiredOpenBaristaOn(WED, RosterFixtures.cafe(HolidayMode.NONE), holidays))
                .isZero();
    }

    // ---- 어김 ----

    @Test
    void reportsOnlyHardConditions() {
        List<RosterAssignment> sixDays = days(MINJI, MON, 6, OPEN, BARISTA);
        RuleBook soft =
                RosterFixtures.cafe(List.of(new Condition(ConditionType.MAX_CONSECUTIVE_DAYS, 5, false)), List.of());
        RuleBook hard =
                RosterFixtures.cafe(List.of(new Condition(ConditionType.MAX_CONSECUTIVE_DAYS, 5, true)), List.of());

        assertThat(rules(soft, sixDays, List.of(), Set.of()).check().violations())
                .isEmpty();
        assertThat(rules(hard, sixDays, List.of(), Set.of()).check().violations())
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.kind()).isEqualTo(ViolationKind.MAX_CONSECUTIVE_DAYS);
                    assertThat(violation.memberIds()).containsExactly(MINJI);
                    assertThat(violation.limit()).isEqualTo(5);
                    assertThat(violation.actual()).isEqualTo(6);
                });
    }

    @Test
    void aMembersOwnWeeklyMaxIsAlwaysHard() {
        List<RosterMember> members = List.of(new RosterMember(MINJI, MINJI, List.of(BARISTA), 2, MemberJoin.START));
        RosterSheet sheet = new RosterSheet(
                MON,
                SUN,
                RosterFixtures.cafe(List.of(), List.of()),
                members,
                List.of(),
                days(MINJI, MON, 3, OPEN, BARISTA),
                Set.of());

        assertThat(new RosterRules(sheet).check().violations()).singleElement().satisfies(violation -> {
            assertThat(violation.kind()).isEqualTo(ViolationKind.WEEKLY_MAX_DAYS);
            assertThat(violation.limit()).isEqualTo(2);
        });
    }

    @Test
    void closingThenOpeningIsFoundFromTheShiftClock() {
        List<RosterAssignment> cells =
                List.of(cell(MINJI, MON, CLOSE, BARISTA), cell(MINJI, MON.plusDays(1), OPEN, BARISTA));
        RuleBook book =
                RosterFixtures.cafe(List.of(new Condition(ConditionType.NO_CLOSE_THEN_OPEN, null, true)), List.of());

        assertThat(rules(book, cells, List.of(), Set.of()).check().violations())
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.NO_CLOSE_THEN_OPEN);
    }

    @Test
    void closingThenOpeningDoesNotApplyWithASingleDayShift() {
        ShiftType only = ShiftType.of("day", "근무", "D", LocalTime.of(9, 0), LocalTime.of(18, 0), 60, null, null);
        RuleBook book = RuleBook.of(
                List.of(),
                List.of(only),
                List.of(new Demand("day", null, 1, 1)),
                null,
                List.of(new Condition(ConditionType.NO_CLOSE_THEN_OPEN, null, true)),
                List.of());
        List<RosterMember> members = List.of(new RosterMember(MINJI, MINJI, List.of(), null, MemberJoin.START));
        List<RosterAssignment> cells = List.of(
                RosterAssignment.manual(MINJI, MON, "day", null),
                RosterAssignment.manual(MINJI, MON.plusDays(1), "day", null));

        assertThat(new RosterRules(new RosterSheet(MON, SUN, book, members, List.of(), cells, Set.of()))
                        .check()
                        .violations())
                .isEmpty();
    }

    @Test
    void togetherPairIsDirectional() {
        Pair pair = new Pair(PairKind.TOGETHER, HAEUN, MINJI, null, null, true);
        RuleBook book = RosterFixtures.cafe(List.of(), List.of(pair));

        List<RosterAssignment> traineeAlone = List.of(cell(HAEUN, WED, OPEN, BARISTA));
        List<RosterAssignment> mentorAlone = List.of(cell(MINJI, WED, OPEN, BARISTA));
        List<RosterAssignment> together = List.of(cell(HAEUN, WED, OPEN, BARISTA), cell(MINJI, WED, OPEN, BARISTA));

        assertThat(rules(book, traineeAlone, List.of(), Set.of()).check().violations())
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.kind()).isEqualTo(ViolationKind.PAIR_TOGETHER);
                    assertThat(violation.memberIds()).containsExactly(HAEUN, MINJI);
                });
        assertThat(rules(book, mentorAlone, List.of(), Set.of()).check().violations())
                .isEmpty();
        assertThat(rules(book, together, List.of(), Set.of()).check().violations())
                .isEmpty();
    }

    @Test
    void pairsOnlyApplyInsideTheirRangeAndWhenHard() {
        Pair outside = new Pair(PairKind.TOGETHER, HAEUN, MINJI, MON, MON.plusDays(1), true);
        Pair soft = new Pair(PairKind.TOGETHER, HAEUN, MINJI, null, null, false);
        List<RosterAssignment> traineeAlone = List.of(cell(HAEUN, WED, OPEN, BARISTA));

        assertThat(rules(RosterFixtures.cafe(List.of(), List.of(outside)), traineeAlone, List.of(), Set.of())
                        .check()
                        .violations())
                .isEmpty();
        assertThat(rules(RosterFixtures.cafe(List.of(), List.of(soft)), traineeAlone, List.of(), Set.of())
                        .check()
                        .violations())
                .isEmpty();
    }

    @Test
    void apartPairFlagsTheSameShiftOnTheSameDay() {
        Pair pair = new Pair(PairKind.APART, MINJI, DOYUN, null, null, true);
        RuleBook book = RosterFixtures.cafe(List.of(), List.of(pair));

        List<RosterAssignment> sameShift = List.of(cell(MINJI, WED, OPEN, BARISTA), cell(DOYUN, WED, OPEN, BARISTA));
        List<RosterAssignment> otherShift = List.of(cell(MINJI, WED, OPEN, BARISTA), cell(DOYUN, WED, CLOSE, BARISTA));

        assertThat(rules(book, sameShift, List.of(), Set.of()).check().violations())
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.PAIR_APART);
        assertThat(rules(book, otherShift, List.of(), Set.of()).check().violations())
                .isEmpty();
    }

    @Test
    void reportsAWaivedViolationAsWaivedAndLeavesItOutOfOpenWarnings() {
        List<RosterAssignment> cells = new ArrayList<>(days(MINJI, MON, 6, OPEN, BARISTA));
        cells.set(5, cells.get(5).withWaived(true));
        RuleBook book =
                RosterFixtures.cafe(List.of(new Condition(ConditionType.MAX_CONSECUTIVE_DAYS, 5, true)), List.of());

        RosterCheck check = rules(book, cells, List.of(), Set.of()).check();

        assertThat(check.violations()).singleElement().satisfies(violation -> assertThat(violation.waived())
                .isTrue());
        assertThat(check.openWarnings()).isEqualTo(check.shortages().size());
    }

    @Test
    void reportsACellInAPositionTheMemberCannotWork() {
        List<RosterAssignment> cells = List.of(cell(MINJI, WED, OPEN, CASHIER));

        assertThat(rules(RosterFixtures.cafe(List.of(), List.of()), cells, List.of(), Set.of())
                        .check()
                        .violations())
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.POSITION_NOT_ALLOWED);
    }

    @Test
    void talliesShiftsHoursWeekendsAndNights() {
        List<RosterAssignment> cells = List.of(cell(MINJI, MON, OPEN, BARISTA), cell(MINJI, SUN, NIGHT, BARISTA));

        MemberTally tally = rules(RosterFixtures.cafe(), cells, List.of(), Set.of(MON)).check().tallies().stream()
                .filter(each -> each.memberId().equals(MINJI))
                .findFirst()
                .orElseThrow();

        assertThat(tally.shifts()).isEqualTo(2);
        assertThat(tally.workedMinutes()).isEqualTo(15 * 60);
        assertThat(tally.weekendShifts()).isEqualTo(1);
        assertThat(tally.nightShifts()).isEqualTo(1);
        assertThat(tally.holidayShifts()).isEqualTo(1);
    }

    // ---- 칸 후보 ----

    @Test
    void sortsPeopleIntoTheFourGroupsOfTheShortageSheet() {
        List<RosterAssignment> cells = new ArrayList<>();
        for (LocalDate date : List.of(MON, MON.plusDays(1), MON.plusDays(3), MON.plusDays(4), MON.plusDays(5))) {
            cells.add(cell(HAEUN, date, OPEN, BARISTA));
        }
        cells.add(cell(DOYUN, MON, CLOSE, BARISTA));
        cells.add(cell(JIHOON, WED, CLOSE, BARISTA));

        CellCandidates found =
                rules(RosterFixtures.cafe(), cells, List.of(), Set.of()).candidates(WED, OPEN, BARISTA);

        assertThat(found.required()).isEqualTo(1);
        assertThat(found.assigned()).isZero();
        assertThat(found.candidates())
                .extracting(Candidate::memberId, Candidate::kind)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(MINJI, CandidateKind.CAN_ADD),
                        org.assertj.core.groups.Tuple.tuple(DOYUN, CandidateKind.CAN_ADD),
                        org.assertj.core.groups.Tuple.tuple(JIHOON, CandidateKind.SWAP),
                        org.assertj.core.groups.Tuple.tuple(HAEUN, CandidateKind.IGNORE_CONDITIONS),
                        org.assertj.core.groups.Tuple.tuple(SEOYEON, CandidateKind.CANNOT));
        Candidate jihoon = found.candidates().get(2);
        assertThat(jihoon.swap().fromShiftId()).isEqualTo(CLOSE);
        assertThat(jihoon.swap().fillers()).containsExactly(MINJI, DOYUN);
        assertThat(found.candidates().get(3).breaks())
                .containsExactly(ViolationKind.WEEKLY_MAX_DAYS, ViolationKind.MAX_CONSECUTIVE_DAYS);
    }

    @Test
    void aSwapNeedsSomeoneToFillTheFreedCell() {
        List<RosterMember> members = List.of(member(JIHOON, BARISTA), member(SEOYEON, CASHIER));
        List<RosterAssignment> cells = List.of(cell(JIHOON, WED, CLOSE, BARISTA));
        RosterSheet sheet = new RosterSheet(MON, SUN, RosterFixtures.cafe(), members, List.of(), cells, Set.of());

        CellCandidates found = new RosterRules(sheet).candidates(WED, OPEN, BARISTA);

        assertThat(found.candidates())
                .filteredOn(candidate -> candidate.memberId().equals(JIHOON))
                .singleElement()
                .satisfies(candidate -> {
                    assertThat(candidate.kind()).isEqualTo(CandidateKind.IGNORE_CONDITIONS);
                    assertThat(candidate.breaks()).containsExactly(ViolationKind.ONE_SHIFT_PER_DAY);
                });
    }

    @Test
    void leavesOutPeopleAlreadyInThatShiftAndRefusesDaysOutsideThePeriod() {
        List<RosterAssignment> cells = List.of(cell(MINJI, WED, OPEN, BARISTA));
        RosterRules rules = rules(RosterFixtures.cafe(), cells, List.of(), Set.of());

        assertThat(rules.candidates(WED, OPEN, BARISTA).candidates())
                .noneMatch(candidate -> candidate.memberId().equals(MINJI));
        assertThatThrownBy(() -> rules.candidates(SUN.plusDays(1), OPEN, BARISTA))
                .isInstanceOf(InvalidRosterException.class);
    }

    // ---- 사전 점검 ----

    @Test
    void precheckComparesWeeklyNeedWithWhatMembersCanWork() {
        RosterPrecheck precheck =
                rules(RosterFixtures.cafe(), List.of(), List.of(), Set.of()).precheck();

        assertThat(precheck.weeks()).singleElement().satisfies(week -> {
            assertThat(week.required()).isEqualTo(5 * 5 + 7 * 2);
            assertThat(week.capacity()).isEqualTo(5 * 5);
            assertThat(week.shortage()).isTrue();
        });
        assertThat(precheck.shortage()).isTrue();
    }

    @Test
    void precheckComparesEachPositionWithWhoCanDoIt() {
        RosterPrecheck precheck =
                rules(RosterFixtures.cafe(), List.of(), List.of(), Set.of()).precheck();

        assertThat(precheck.positions())
                .filteredOn(load -> load.positionId().equals(CASHIER))
                .singleElement()
                .satisfies(load -> {
                    assertThat(load.capableMembers()).isEqualTo(1);
                    assertThat(load.peakDemand()).isEqualTo(2);
                    assertThat(load.peakCapacity()).isEqualTo(1);
                    assertThat(load.weekRequired()).isEqualTo(14);
                    assertThat(load.weekCapacity()).isEqualTo(5);
                    assertThat(load.shortage()).isTrue();
                });
        assertThat(precheck.positions())
                .filteredOn(load -> load.positionId().equals(BARISTA))
                .singleElement()
                .satisfies(load -> {
                    assertThat(load.capableMembers()).isEqualTo(4);
                    assertThat(load.peakDemand()).isEqualTo(5);
                    assertThat(load.peakDate().getDayOfWeek())
                            .isIn(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY);
                });
    }

    @Test
    void precheckComparesNightsWithNightCapablePeopleTimesTheMonthlyMax() {
        RuleBook book =
                RosterFixtures.cafe(List.of(new Condition(ConditionType.MONTHLY_MAX_NIGHTS, 1, true)), List.of());

        RosterPrecheck precheck = rules(book, List.of(), List.of(), Set.of()).precheck();

        assertThat(precheck.nights()).singleElement().satisfies(load -> {
            assertThat(load.nightsNeeded()).isEqualTo(7);
            assertThat(load.nightCapableMembers()).isEqualTo(4);
            assertThat(load.perMemberMax()).isEqualTo(1);
            assertThat(load.capacity()).isEqualTo(4);
            assertThat(load.shortage()).isTrue();
        });
    }

    @Test
    void precheckHasNoNightLineWithoutNightShifts() {
        ShiftType day = ShiftType.of("day", "근무", "D", LocalTime.of(9, 0), LocalTime.of(18, 0), 60, null, null);
        RuleBook book = RuleBook.of(List.of(), List.of(day), List.of(new Demand("day", null, 1, 1)), null, null, null);
        List<RosterMember> members = List.of(new RosterMember(MINJI, MINJI, List.of(), null, MemberJoin.START));

        RosterPrecheck precheck =
                new RosterRules(new RosterSheet(MON, SUN, book, members, List.of(), List.of(), Set.of())).precheck();

        assertThat(precheck.nights()).isEmpty();
        assertThat(precheck.positions()).isEmpty();
        assertThat(precheck.weeks()).singleElement().satisfies(week -> assertThat(week.capacity())
                .isEqualTo(5));
    }

    private static int requiredOpenBaristaOn(LocalDate date, RuleBook book, Set<LocalDate> holidays) {
        return rules(book, List.of(), List.of(), holidays).check().shortages().stream()
                .filter(shortage -> shortage.date().equals(date)
                        && shortage.shiftId().equals(OPEN)
                        && BARISTA.equals(shortage.positionId()))
                .mapToInt(Shortage::required)
                .findFirst()
                .orElse(0);
    }

    private static RosterRules rules(
            RuleBook book, List<RosterAssignment> cells, List<DayDemand> overrides, Set<LocalDate> holidays) {
        return new RosterRules(new RosterSheet(MON, SUN, book, MEMBERS, overrides, cells, holidays));
    }

    private static RosterMember member(UUID userId, String position) {
        return new RosterMember(userId, userId, List.of(position), null, MemberJoin.START);
    }

    private static RosterAssignment cell(UUID userId, LocalDate date, String shiftId, String positionId) {
        return RosterAssignment.manual(userId, date, shiftId, positionId);
    }

    private static List<RosterAssignment> days(
            UUID userId, LocalDate from, int count, String shiftId, String positionId) {
        return from.datesUntil(from.plusDays(count))
                .map(date -> cell(userId, date, shiftId, positionId))
                .toList();
    }
}
