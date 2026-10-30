package com.jaeychoi.omnime.domain.roster.check;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/** 근무 조건 하나 = 검사 하나. 조건마다 걸리는 경우와 걸리지 않는 바로 옆 경우를 함께 둔다. */
class MemberShiftsTest {

    private static final UUID MINJI = UUID.randomUUID();
    /** 2026-12-07은 월요일이다. */
    private static final LocalDate MON = LocalDate.of(2026, 12, 7);

    private static final ShiftType OPEN =
            ShiftType.of("open", "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, null);
    private static final ShiftType CLOSE =
            ShiftType.of("close", "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, null);
    private static final ShiftType NIGHT =
            ShiftType.of("night", "나이트", "N", LocalTime.of(22, 0), LocalTime.of(7, 0), 60, null, null);
    private static final ShiftType LATE =
            ShiftType.of("late", "늦은 오후", "L", LocalTime.of(13, 0), LocalTime.of(21, 0), 0, null, null);

    @Test
    void weeklyMaxDaysCountsDistinctDaysInAMondayWeek() {
        MemberShifts six = shifts(days(MON, 6, OPEN));
        MemberShifts fiveAcrossWeeks = shifts(days(MON.plusDays(3), 5, OPEN));

        assertThat(six.weeklyMaxDays(5)).singleElement().satisfies(violation -> {
            assertThat(violation.kind()).isEqualTo(ViolationKind.WEEKLY_MAX_DAYS);
            assertThat(violation.limit()).isEqualTo(5);
            assertThat(violation.actual()).isEqualTo(6);
            assertThat(violation.dates()).hasSize(6);
        });
        assertThat(fiveAcrossWeeks.weeklyMaxDays(4)).isEmpty();
    }

    @Test
    void weeklyMinDaysOnlyJudgesWholeWeeksInsideThePeriod() {
        MemberShifts one = shifts(days(MON, 1, OPEN));

        assertThat(one.weeklyMinDays(2, MON, MON.plusDays(6), java.util.Set.of()))
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.actual()).isEqualTo(1);
                    assertThat(violation.dates()).hasSize(7);
                });
        assertThat(one.weeklyMinDays(2, MON.plusDays(1), MON.plusDays(6), java.util.Set.of()))
                .isEmpty();
    }

    @Test
    void maxConsecutiveDaysFindsRunsOverTheLimit() {
        List<RosterAssignment> cells = new ArrayList<>(days(MON, 6, OPEN));
        cells.addAll(days(MON.plusDays(7), 5, OPEN));

        assertThat(shifts(cells).maxConsecutiveDays(5))
                .singleElement()
                .satisfies(violation -> assertThat(violation.actual()).isEqualTo(6));
        assertThat(shifts(days(MON, 5, OPEN)).maxConsecutiveDays(5)).isEmpty();
    }

    @Test
    void minRestHoursMeasuresFromEndToNextDaysStart() {
        MemberShifts closeThenOpen = shifts(List.of(cell(MON, CLOSE), cell(MON.plusDays(1), OPEN)));
        MemberShifts openThenOpen = shifts(List.of(cell(MON, OPEN), cell(MON.plusDays(1), OPEN)));

        assertThat(closeThenOpen.minRestHours(11)).singleElement().satisfies(violation -> {
            assertThat(violation.limit()).isEqualTo(11);
            assertThat(violation.actual()).isEqualTo(8);
        });
        assertThat(openThenOpen.minRestHours(11)).isEmpty();
    }

    @Test
    void minRestHoursIgnoresTwoShiftsOnTheSameDay() {
        assertThat(shifts(List.of(cell(MON, OPEN), cell(MON, CLOSE))).minRestHours(11))
                .isEmpty();
    }

    @Test
    void weeklyMaxHoursSumsWorkedTimeWithoutBreaks() {
        MemberShifts sevenOpens = shifts(days(MON, 7, OPEN));

        assertThat(sevenOpens.weeklyMaxHours(48)).singleElement().satisfies(violation -> assertThat(violation.actual())
                .isEqualTo(49));
        assertThat(sevenOpens.weeklyMaxHours(49)).isEmpty();
    }

    @Test
    void maxConsecutiveNightsOnlyCountsNightShifts() {
        List<RosterAssignment> cells = new ArrayList<>(days(MON, 4, NIGHT));

        assertThat(shifts(cells).maxConsecutiveNights(3))
                .singleElement()
                .satisfies(violation -> assertThat(violation.actual()).isEqualTo(4));
        assertThat(shifts(days(MON, 4, OPEN)).maxConsecutiveNights(3)).isEmpty();
    }

    @Test
    void restAfterNightsAppliesAfterTwoNightsInARow() {
        MemberShifts twoNightsThenOpen =
                shifts(List.of(cell(MON, NIGHT), cell(MON.plusDays(1), NIGHT), cell(MON.plusDays(3), OPEN)));
        MemberShifts oneNightThenOpen = shifts(List.of(cell(MON, NIGHT), cell(MON.plusDays(2), OPEN)));

        assertThat(twoNightsThenOpen.restAfterNights(48)).singleElement().satisfies(violation -> {
            assertThat(violation.actual()).isEqualTo(24);
            assertThat(violation.cells()).hasSize(3);
        });
        assertThat(oneNightThenOpen.restAfterNights(48)).isEmpty();
    }

    @Test
    void monthlyMaxNightsCountsPerCalendarMonth() {
        List<RosterAssignment> cells = new ArrayList<>();
        for (int i = 0; i < 15; i += 2) {
            cells.add(cell(LocalDate.of(2026, 12, 1).plusDays(i), NIGHT));
        }
        cells.add(cell(LocalDate.of(2027, 1, 2), NIGHT));

        assertThat(shifts(cells).monthlyMaxNights(7)).singleElement().satisfies(violation -> {
            assertThat(violation.actual()).isEqualTo(8);
            assertThat(violation.dates()).allMatch(date -> date.getMonthValue() == 12);
        });
    }

    @Test
    void noNightOffDayCatchesNightOffThenMorning() {
        MemberShifts nightOffDay = shifts(List.of(cell(MON, NIGHT), cell(MON.plusDays(2), OPEN)));
        MemberShifts nightOffEvening = shifts(List.of(cell(MON, NIGHT), cell(MON.plusDays(2), CLOSE)));

        assertThat(nightOffDay.noNightOffDay()).singleElement().satisfies(violation -> assertThat(violation.dates())
                .containsExactly(MON, MON.plusDays(2)));
        assertThat(nightOffEvening.noNightOffDay()).isEmpty();
    }

    @Test
    void oneShiftPerDayFlagsDaysWithTwoShifts() {
        assertThat(shifts(List.of(cell(MON, OPEN), cell(MON, CLOSE))).oneShiftPerDay())
                .singleElement()
                .satisfies(violation -> assertThat(violation.actual()).isEqualTo(2));
        assertThat(shifts(List.of(cell(MON, OPEN), cell(MON.plusDays(1), CLOSE)))
                        .oneShiftPerDay())
                .isEmpty();
    }

    @Test
    void noCloseThenOpenFlagsClosingFollowedByOpening() {
        MemberShifts closeOpen = shifts(List.of(cell(MON, CLOSE), cell(MON.plusDays(1), OPEN)));
        MemberShifts closeLate = shifts(List.of(cell(MON, CLOSE), cell(MON.plusDays(1), LATE)));

        assertThat(closeOpen.noCloseThenOpen(Set.of("close"), Set.of("open"))).hasSize(1);
        assertThat(closeLate.noCloseThenOpen(Set.of("close"), Set.of("open"))).isEmpty();
    }

    @Test
    void positionsNotAllowedFlagsCellsOutsideTheMembersPositions() {
        RosterAssignment cashier = RosterAssignment.manual(MINJI, MON, "open", "cashier");
        RosterAssignment barista = RosterAssignment.manual(MINJI, MON.plusDays(1), "open", "barista");
        MemberShifts mixed =
                new MemberShifts(MINJI, List.of(new WorkedShift(cashier, OPEN), new WorkedShift(barista, OPEN)));

        assertThat(mixed.positionsNotAllowed("barista"::equals))
                .singleElement()
                .satisfies(violation -> assertThat(violation.cells()).containsExactly(cashier));
    }

    @Test
    void aViolationIsWaivedWhenAnyOfItsCellsIsWaived() {
        List<RosterAssignment> cells = new ArrayList<>(days(MON, 6, OPEN));
        cells.set(5, cells.get(5).withWaived(true));

        assertThat(shifts(cells).maxConsecutiveDays(5))
                .singleElement()
                .satisfies(violation -> assertThat(violation.waived()).isTrue());
    }

    private static MemberShifts shifts(List<RosterAssignment> cells) {
        return new MemberShifts(
                MINJI,
                cells.stream()
                        .map(cell -> new WorkedShift(cell, shiftOf(cell.shiftId())))
                        .toList());
    }

    private static ShiftType shiftOf(String id) {
        return switch (id) {
            case "open" -> OPEN;
            case "close" -> CLOSE;
            case "night" -> NIGHT;
            default -> LATE;
        };
    }

    private static List<RosterAssignment> days(LocalDate from, int count, ShiftType shift) {
        return from.datesUntil(from.plusDays(count))
                .map(date -> cell(date, shift))
                .toList();
    }

    private static RosterAssignment cell(LocalDate date, ShiftType shift) {
        return RosterAssignment.manual(MINJI, date, shift.id(), "barista");
    }
}
