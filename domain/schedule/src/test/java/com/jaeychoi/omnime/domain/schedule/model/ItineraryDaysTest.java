package com.jaeychoi.omnime.domain.schedule.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class ItineraryDaysTest {

    private static final ItineraryDays TRIP = new ItineraryDays(LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 5));

    @Test
    void movingTheWholeTripShiftsByThatManyDays() {
        ItineraryDays later = new ItineraryDays(LocalDate.of(2026, 10, 4), LocalDate.of(2026, 10, 6));

        assertEquals(1, later.shiftedFrom(TRIP));
    }

    /** 늘리거나 줄인 것은 옮긴 것이 아니다 — 코스를 건드리지 않는다. */
    @Test
    void stretchingOrShrinkingIsNotAMove() {
        ItineraryDays longer = new ItineraryDays(LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 5));
        ItineraryDays shorter = new ItineraryDays(LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 4));

        assertEquals(0, longer.shiftedFrom(TRIP));
        assertEquals(0, shorter.shiftedFrom(TRIP));
    }
}
