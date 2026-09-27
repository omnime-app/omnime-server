package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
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

    /** 옛 앱이 여정 종류에 시각을 붙여 보내도 저장은 여정의 모양이다. 거절하면 까닭 모를 저장 실패가 된다. */
    @Test
    void aScheduleInAnItineraryCategoryIsSavedAsAWholeDay() {
        UUID userId = UUID.randomUUID();
        UUID trip = UUID.randomUUID();
        CreateSchedule withItinerary =
                new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll(), user -> Set.of(trip));
        OffsetDateTime startAt = OffsetDateTime.parse("2026-10-03T14:00:00+09:00");

        Schedule created = withItinerary.create(
                userId,
                new NewSchedule(
                        "제주 여행",
                        null,
                        startAt,
                        startAt.plusHours(2),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        trip,
                        List.of(),
                        null,
                        null));

        assertTrue(created.allDay());
        assertEquals(OffsetDateTime.parse("2026-10-03T00:00:00+09:00"), created.startAt());
        assertEquals(OffsetDateTime.parse("2026-10-04T00:00:00+09:00"), created.endAt());
    }
}
