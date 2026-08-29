package com.jaeychoi.omnime.domain.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UpdateScheduleTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final UpdateSchedule updateSchedule = new UpdateSchedule(schedules);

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

    private static NewSchedule newSchedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
