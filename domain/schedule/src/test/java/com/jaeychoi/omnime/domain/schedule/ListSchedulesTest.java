package com.jaeychoi.omnime.domain.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ListSchedulesTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ListSchedules listSchedules = new ListSchedules(schedules, Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 같은 시각에 시작하는 일정이 흔하다. id를 타이브레이커로 쓰지 않으면 페이지 경계에서 항목이
     * 중복되거나 누락된다 — 이 테스트가 그걸 고정한다.
     */
    @Test
    void cursorPaginationAcrossIdenticalStartTimesHasNoDuplicatesOrGaps() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime sameStart = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        List<Schedule> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            created.add(schedules.save(Schedule.create(userId, scheduleAt(sameStart))));
        }
        List<UUID> expected = created.stream()
                .sorted(Comparator.comparing(Schedule::id))
                .map(Schedule::id)
                .toList();

        List<UUID> collected = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;
        while (hasNext) {
            CursorPage<Schedule> page = listSchedules.list(userId, sameStart, cursor, 2);
            page.content().forEach(schedule -> collected.add(schedule.id()));
            cursor = page.nextCursor();
            hasNext = page.hasNext();
        }

        assertEquals(expected, collected);
    }

    @Test
    void lastPageHasNoNextCursor() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        schedules.save(Schedule.create(userId, scheduleAt(startAt)));

        CursorPage<Schedule> page = listSchedules.list(userId, startAt, null, 20);

        assertFalse(page.hasNext());
        assertNull(page.nextCursor());
    }

    @Test
    void invalidCursorIsRejected() {
        assertThrows(
                InvalidScheduleCursorException.class,
                () -> listSchedules.list(UUID.randomUUID(), null, "not-a-valid-cursor!!", 20));
    }

    @Test
    void cursorTakesPrecedenceOverFrom() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime early = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        OffsetDateTime late = OffsetDateTime.parse("2026-09-02T09:00:00Z");
        Schedule earlySchedule = schedules.save(Schedule.create(userId, scheduleAt(early)));
        schedules.save(Schedule.create(userId, scheduleAt(late)));

        String cursorBeforeEarly = new ScheduleCursor(early.minusSeconds(1), earlySchedule.id()).encode();

        // from은 두 일정보다 한참 뒤지만, 커서가 있으므로 무시되고 둘 다 반환돼야 한다.
        CursorPage<Schedule> page = listSchedules.list(userId, late.plusDays(1), cursorBeforeEarly, 20);

        assertEquals(2, page.content().size());
    }

    private static NewSchedule scheduleAt(OffsetDateTime startAt) {
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
