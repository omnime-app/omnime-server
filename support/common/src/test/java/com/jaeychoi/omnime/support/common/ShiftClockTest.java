package com.jaeychoi.omnime.support.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

class ShiftClockTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 3);

    @Test
    void endsTheNextDayWhenTheEndIsEarlierThanTheStart() {
        LocalTime start = LocalTime.of(23, 0);
        LocalTime end = LocalTime.of(7, 0);

        assertThat(ShiftClock.lengthMinutes(start, end)).isEqualTo(8 * 60);
        assertThat(ShiftClock.endsNextDay(start, end)).isTrue();
        assertThat(ShiftClock.endOn(DAY, start, end)).isEqualTo(LocalDateTime.of(2026, 11, 4, 7, 0));
    }

    @Test
    void staysOnTheSameDayWhenTheEndIsLater() {
        LocalTime start = LocalTime.of(7, 0);
        LocalTime end = LocalTime.of(15, 0);

        assertThat(ShiftClock.lengthMinutes(start, end)).isEqualTo(8 * 60);
        assertThat(ShiftClock.endsNextDay(start, end)).isFalse();
        assertThat(ShiftClock.startOn(DAY, start)).isEqualTo(LocalDateTime.of(2026, 11, 3, 7, 0));
        assertThat(ShiftClock.endOn(DAY, start, end)).isEqualTo(LocalDateTime.of(2026, 11, 3, 15, 0));
    }

    @Test
    void callsAShiftNightOnlyWhenItSpendsThreeHoursInTheNightWindow() {
        assertThat(ShiftClock.autoNight(LocalTime.of(23, 0), LocalTime.of(7, 0)))
                .isTrue();
        assertThat(ShiftClock.autoNight(LocalTime.of(15, 0), LocalTime.of(23, 0)))
                .isFalse();
        assertThat(ShiftClock.autoNight(LocalTime.of(19, 0), LocalTime.of(1, 0)))
                .isTrue();
        assertThat(ShiftClock.autoNight(LocalTime.of(4, 0), LocalTime.of(12, 0)))
                .isFalse();
        assertThat(ShiftClock.autoNight(LocalTime.of(3, 0), LocalTime.of(12, 0)))
                .isTrue();
        assertThat(ShiftClock.autoNight(LocalTime.of(9, 0), LocalTime.of(9, 0))).isFalse();
    }
}
