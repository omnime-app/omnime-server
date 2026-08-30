package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

class GetScheduleTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final GetSchedule getSchedule = new GetSchedule(schedules);

    @Test
    void returnsTheOwnersSchedule() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(userId, newSchedule()));

        assertEquals(schedule, getSchedule.byIdForUser(userId, schedule.id()));
    }

    @Test
    void nonExistentScheduleIsReportedAsNotFound() {
        assertThrows(
                ScheduleNotFoundException.class, () -> getSchedule.byIdForUser(UUID.randomUUID(), UUID.randomUUID()));
    }

    /** 다른 사용자의 일정에 접근하면 403이 아니라 404다 — 그 id가 존재한다는 사실을 노출하지 않는다. */
    @Test
    void anotherUsersScheduleIsReportedAsNotFoundRatherThanForbidden() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        Schedule schedule = schedules.save(Schedule.create(owner, newSchedule()));

        assertThrows(ScheduleNotFoundException.class, () -> getSchedule.byIdForUser(intruder, schedule.id()));
    }

    private static NewSchedule newSchedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
