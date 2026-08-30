package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

class DeleteScheduleTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final DeleteSchedule deleteSchedule = new DeleteSchedule(schedules);

    @Test
    void hardDeletesTheOwnersSchedule() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(userId, newSchedule()));

        deleteSchedule.delete(userId, schedule.id());

        assertTrue(schedules.findByIdAndUserId(schedule.id(), userId).isEmpty());
    }

    @Test
    void anotherUsersScheduleCannotBeDeletedAndIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(owner, newSchedule()));

        assertThrows(ScheduleNotFoundException.class, () -> deleteSchedule.delete(intruder, schedule.id()));
        assertTrue(schedules.findByIdAndUserId(schedule.id(), owner).isPresent());
    }

    private static NewSchedule newSchedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
