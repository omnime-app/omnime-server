package com.jaeychoi.omnime.domain.schedule.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;

class ScheduleTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    @Test
    void timedScheduleRequiresEndAtAfterStartAt() {
        NewSchedule input = newSchedule(START_AT, START_AT.plusHours(1), false);

        Schedule schedule = Schedule.create(USER_ID, input);

        assertEquals(START_AT, schedule.startAt());
        assertEquals(START_AT.plusHours(1), schedule.endAt());
        assertEquals(ScheduleSource.MANUAL, schedule.source());
        assertNull(schedule.interpretationId());
        assertEquals(ScheduleStatus.ACTIVE, schedule.status());
    }

    @Test
    void rejectsMissingEndAtWhenNotAllDay() {
        NewSchedule input = newSchedule(START_AT, null, false);

        assertThrows(ScheduleEndAtRequiredException.class, () -> Schedule.create(USER_ID, input));
    }

    @Test
    void allowsAZeroLengthSchedule() {
        NewSchedule input = newSchedule(START_AT, START_AT, false);

        Schedule schedule = Schedule.create(USER_ID, input);

        assertEquals(START_AT, schedule.endAt());
    }

    @Test
    void rejectsEndAtBeforeStartAt() {
        NewSchedule input = newSchedule(START_AT, START_AT.minusSeconds(1), false);

        assertThrows(InvalidScheduleTimeRangeException.class, () -> Schedule.create(USER_ID, input));
    }

    @Test
    void allDayScheduleDoesNotRequireEndAt() {
        NewSchedule input = newSchedule(START_AT, null, true);

        Schedule schedule = Schedule.create(USER_ID, input);

        assertTrue(schedule.allDay());
        assertNull(schedule.endAt());
    }

    @Test
    void rejectsInvalidTimezone() {
        NewSchedule input = new NewSchedule(
                "title", null, START_AT, START_AT.plusHours(1), false, "Not/AZone", null, null, List.of());

        assertThrows(InvalidTimezoneException.class, () -> Schedule.create(USER_ID, input));
    }

    @Test
    void deduplicatesReminderOffsets() {
        NewSchedule input = new NewSchedule(
                "title", null, START_AT, START_AT.plusHours(1), false, "UTC", null, null, List.of(10, 1440, 10));

        Schedule schedule = Schedule.create(USER_ID, input);

        assertEquals(List.of(10, 1440), schedule.reminderMinutesBeforeList());
    }

    @Test
    void rejectsNegativeReminderOffset() {
        NewSchedule input =
                new NewSchedule("title", null, START_AT, START_AT.plusHours(1), false, "UTC", null, null, List.of(-1));

        assertThrows(InvalidReminderOffsetException.class, () -> Schedule.create(USER_ID, input));
    }

    @Test
    void defaultsToNoRecurrenceWhenNoneIsGiven() {
        Schedule schedule = Schedule.create(USER_ID, newSchedule(START_AT, START_AT.plusHours(1), false));

        assertEquals(ScheduleRecurrence.NONE, schedule.recurrence());
        assertNull(schedule.recurrenceEndAt());
    }

    @Test
    void keepsTheRecurrenceRuleItWasCreatedWith() {
        Schedule schedule = Schedule.create(USER_ID, recurring(ScheduleRecurrence.WEEKLY, START_AT.plusDays(30)));

        assertEquals(ScheduleRecurrence.WEEKLY, schedule.recurrence());
        assertEquals(START_AT.plusDays(30), schedule.recurrenceEndAt());
    }

    @Test
    void rejectsRecurrenceEndAtBeforeStartAt() {
        NewSchedule input = recurring(ScheduleRecurrence.DAILY, START_AT.minusDays(1));

        assertThrows(InvalidRecurrenceEndAtException.class, () -> Schedule.create(USER_ID, input));
    }

    @Test
    void applyingKeepsTheRecurrenceWhenItIsNotGiven() {
        Schedule original = Schedule.create(USER_ID, recurring(ScheduleRecurrence.DAILY, null));

        Schedule updated =
                original.applying(new ScheduleUpdate("새 제목", null, null, null, null, null, null, null, null));

        assertEquals(ScheduleRecurrence.DAILY, updated.recurrence());
    }

    @Test
    void applyingStopsTheRecurrenceWhenNoneIsGivenExplicitly() {
        Schedule original = Schedule.create(USER_ID, recurring(ScheduleRecurrence.DAILY, null));

        Schedule updated = original.applying(new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                ScheduleRecurrence.NONE,
                null,
                false));

        assertEquals(ScheduleRecurrence.NONE, updated.recurrence());
    }

    @Test
    void applyingOnlyChangesGivenFields() {
        Schedule original = Schedule.create(USER_ID, newSchedule(START_AT, START_AT.plusHours(1), false));

        Schedule updated =
                original.applying(new ScheduleUpdate("새 제목", null, null, null, null, null, null, null, null));

        assertEquals("새 제목", updated.title());
        assertEquals(original.description(), updated.description());
        assertEquals(original.startAt(), updated.startAt());
        assertEquals(original.endAt(), updated.endAt());
        assertEquals(original.timezone(), updated.timezone());
        assertEquals(original.reminderMinutesBeforeList(), updated.reminderMinutesBeforeList());
        assertEquals(original.id(), updated.id());
    }

    @Test
    void applyingRejectsMissingEndAtWhenSwitchingOffAllDayWithoutProvidingOne() {
        Schedule allDaySchedule = Schedule.create(USER_ID, newSchedule(START_AT, null, true));

        ScheduleUpdate update = new ScheduleUpdate(null, null, null, null, false, null, null, null, null);

        assertThrows(ScheduleEndAtRequiredException.class, () -> allDaySchedule.applying(update));
    }

    @Test
    void applyingReplacesRemindersEntirelyWhenProvided() {
        Schedule original = Schedule.create(
                USER_ID,
                new NewSchedule(
                        "title", null, START_AT, START_AT.plusHours(1), false, "UTC", null, null, List.of(10, 30)));

        Schedule updated =
                original.applying(new ScheduleUpdate(null, null, null, null, null, null, null, null, List.of(60)));

        assertEquals(List.of(60), updated.reminderMinutesBeforeList());
    }

    @Test
    void applyingKeepsRemindersUnchangedWhenNotProvided() {
        Schedule original = Schedule.create(
                USER_ID,
                new NewSchedule(
                        "title", null, START_AT, START_AT.plusHours(1), false, "UTC", null, null, List.of(10, 30)));

        Schedule updated =
                original.applying(new ScheduleUpdate("변경 제목", null, null, null, null, null, null, null, null));

        assertEquals(List.of(10, 30), updated.reminderMinutesBeforeList());
    }

    private static NewSchedule recurring(ScheduleRecurrence recurrence, OffsetDateTime recurrenceEndAt) {
        return new NewSchedule(
                "title",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                recurrence,
                recurrenceEndAt);
    }

    private static NewSchedule newSchedule(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        return new NewSchedule(
                "title", "description", startAt, endAt, allDay, "Asia/Seoul", "location", "#fff", List.of());
    }
}
