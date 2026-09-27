package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;

class UpdateScheduleTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final UpdateSchedule updateSchedule =
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());

    @Test
    void updatesOnlyTheGivenFields() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(userId, newSchedule()));

        Schedule updated = updateSchedule.update(
                userId, schedule.id(), new ScheduleUpdate("새 제목", null, null, null, null, null, null, null, null));

        assertEquals("새 제목", updated.title());
        assertEquals(schedule.startAt(), updated.startAt());
    }

    @Test
    void anotherUsersScheduleCannotBeUpdatedAndIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(owner, newSchedule()));
        ScheduleUpdate update = new ScheduleUpdate("탈취", null, null, null, null, null, null, null, null);

        assertThrows(ScheduleNotFoundException.class, () -> updateSchedule.update(intruder, schedule.id(), update));
    }

    /** 여정 종류로 옮기면 저장된 값이 곧바로 여정의 모양이 된다 — 하루 종일, 반복 없음. */
    @Test
    void movingIntoAnItineraryCategoryFoldsTheScheduleIntoAWholeDay() {
        UUID userId = UUID.randomUUID();
        UUID trip = UUID.randomUUID();
        UpdateSchedule withItinerary =
                new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll(), user -> Set.of(trip));
        Schedule schedule = schedules.save(Schedule.create(userId, newSchedule()));

        Schedule updated = withItinerary.update(userId, schedule.id(), movingTo(trip, ScheduleRecurrence.DAILY));

        assertTrue(updated.allDay());
        assertEquals(OffsetDateTime.parse("2026-09-01T00:00:00Z"), updated.startAt());
        assertEquals(OffsetDateTime.parse("2026-09-02T00:00:00Z"), updated.endAt());
        assertEquals(ScheduleRecurrence.NONE, updated.recurrence());
    }

    @Test
    void anotherCategoryIsLeftAsItIs() {
        UUID userId = UUID.randomUUID();
        UpdateSchedule withItinerary = new UpdateSchedule(
                schedules, InMemoryScheduleCategoryOwnership.allowingAll(), user -> Set.of(UUID.randomUUID()));
        Schedule schedule = schedules.save(Schedule.create(userId, newSchedule()));

        Schedule updated =
                withItinerary.update(userId, schedule.id(), movingTo(UUID.randomUUID(), ScheduleRecurrence.DAILY));

        assertFalse(updated.allDay());
        assertEquals(ScheduleRecurrence.DAILY, updated.recurrence());
    }

    private static ScheduleUpdate movingTo(UUID categoryId, ScheduleRecurrence recurrence) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, categoryId, false, null, recurrence, null, false);
    }

    private static NewSchedule newSchedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
