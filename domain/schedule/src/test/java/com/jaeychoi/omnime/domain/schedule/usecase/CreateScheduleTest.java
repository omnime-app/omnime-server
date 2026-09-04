package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;

class CreateScheduleTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final CreateSchedule createSchedule =
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());

    @Test
    void createsAndPersistsAManualSchedule() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        NewSchedule input = new NewSchedule(
                "회의", "설명", startAt, startAt.plusHours(1), false, "Asia/Seoul", "회의실", "#00ff00", List.of(10));

        Schedule created = createSchedule.create(userId, input);

        assertNotNull(created.id());
        assertEquals(userId, created.userId());
        assertEquals(ScheduleSource.MANUAL, created.source());

        Schedule persisted = schedules.findByIdAndUserId(created.id(), userId).orElseThrow();
        assertEquals(created, persisted);
    }
}
