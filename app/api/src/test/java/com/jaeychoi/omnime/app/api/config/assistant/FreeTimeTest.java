package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;

class FreeTimeTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate TUESDAY = LocalDate.of(2026, 11, 3);

    private static ZonedDateTime at(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute).atZone(SEOUL);
    }

    @Test
    void leavesTheGapsAroundBusyTimesWithinTheWindow() {
        FreeTime evening = FindFreeTimeTool.windowOf("evening", Duration.ofMinutes(60));
        List<FreeTime.Busy> busy = List.of(new FreeTime.Busy(at(TUESDAY, 19, 0), at(TUESDAY, 20, 30)));

        List<FreeTime.Slot> slots = evening.within(TUESDAY, TUESDAY, SEOUL, busy);

        assertThat(slots)
                .containsExactly(
                        new FreeTime.Slot(at(TUESDAY, 18, 0), at(TUESDAY, 19, 0)),
                        new FreeTime.Slot(at(TUESDAY, 20, 30), at(TUESDAY, 22, 0)));
    }

    @Test
    void dropsSlotsShorterThanAsked() {
        FreeTime evening = FindFreeTimeTool.windowOf("18:00-20:00", Duration.ofMinutes(90));
        List<FreeTime.Busy> busy = List.of(new FreeTime.Busy(at(TUESDAY, 18, 30), at(TUESDAY, 19, 30)));

        assertThat(evening.within(TUESDAY, TUESDAY, SEOUL, busy)).isEmpty();
    }

    @Test
    void overlappingBusyTimesDoNotOpenAGap() {
        FreeTime day = FindFreeTimeTool.windowOf("", Duration.ofMinutes(30));
        List<FreeTime.Busy> busy = List.of(
                new FreeTime.Busy(at(TUESDAY, 9, 0), at(TUESDAY, 13, 0)),
                new FreeTime.Busy(at(TUESDAY, 10, 0), at(TUESDAY, 12, 0)),
                new FreeTime.Busy(at(TUESDAY, 13, 0), at(TUESDAY, 22, 0)));

        assertThat(day.within(TUESDAY, TUESDAY, SEOUL, busy)).isEmpty();
    }

    @Test
    void refusesUnknownPartsOfDay() {
        assertThatThrownBy(() -> FindFreeTimeTool.windowOf("teatime", Duration.ofMinutes(30)))
                .isInstanceOf(ToolRejectedException.class);
    }

    @Test
    void daysAreCountedInTheUsersZoneAndCapped() {
        DayRange range = DayRange.of("2026-11-02", "2026-11-08", SEOUL);

        assertThat(range.startAt().toString()).isEqualTo("2026-11-02T00:00+09:00");
        assertThat(range.endAt().toString()).isEqualTo("2026-11-09T00:00+09:00");
        assertThatThrownBy(() -> DayRange.of("2026-01-01", "2026-12-31", SEOUL))
                .isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> DayRange.of("next week", "2026-11-08", SEOUL))
                .isInstanceOf(ToolRejectedException.class);
    }
}
