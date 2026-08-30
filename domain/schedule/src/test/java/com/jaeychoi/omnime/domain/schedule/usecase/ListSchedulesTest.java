package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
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

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;
import com.jaeychoi.omnime.domain.schedule.model.CursorPage;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;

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

        String cursorBeforeEarly =
                new ScheduleCursor(early.minusDays(1), early.minusSeconds(1), earlySchedule.id()).encode();

        // from은 두 일정보다 한참 뒤지만, 커서가 있으므로 무시되고 둘 다 반환돼야 한다.
        CursorPage<Schedule> page = listSchedules.list(userId, late.plusDays(1), cursorBeforeEarly, 20);

        assertEquals(2, page.content().size());
    }

    /**
     * 지금 14:00에 13:00~15:00 회의가 진행 중이다. 시작 시각만 보면 {@code startAt(13:00) <
     * anchor(14:00)}라 목록에서 빠지지만, 아직 끝나지 않았으므로 포함돼야 한다.
     */
    @Test
    void ongoingScheduleIsIncludedInFirstPage() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-09-01T14:00:00Z");
        Schedule ongoing = schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "ongoing", null, now.minusHours(1), now.plusHours(1), false, "UTC", null, null, List.of())));

        CursorPage<Schedule> page = listSchedules.list(userId, now, null, 20);

        assertThat(page.content()).extracting(Schedule::id).containsExactly(ongoing.id());
    }

    /**
     * 진행 중인 일정보다 늦게 시작했지만 이미 끝난 일정은 정렬상 다음 페이지에 위치할 수 있다. anchor를
     * 커서에 실어 페이지가 넘어가도 같은 기준으로 걸러내지 않으면 이 일정이 뒤늦게 끼어든다.
     */
    @Test
    void alreadyEndedScheduleNeverAppearsEvenOnLaterPages() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-09-01T14:00:00Z");
        Schedule ongoing = schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "ongoing", null, now.minusHours(1), now.plusHours(1), false, "UTC", null, null, List.of())));
        schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "already ended",
                        null,
                        now.minusHours(1).plusMinutes(30),
                        now.minusMinutes(15),
                        false,
                        "UTC",
                        null,
                        null,
                        List.of())));
        Schedule future = schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "future", null, now.plusHours(2), now.plusHours(3), false, "UTC", null, null, List.of())));

        List<UUID> collected = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;
        while (hasNext) {
            CursorPage<Schedule> page = listSchedules.list(userId, now, cursor, 1);
            page.content().forEach(schedule -> collected.add(schedule.id()));
            cursor = page.nextCursor();
            hasNext = page.hasNext();
        }

        assertThat(collected).containsExactly(ongoing.id(), future.id());
    }

    /** {@code endAt}이 없는 일정(종일 등)은 {@code startAt}만으로 진행 여부를 판정한다. */
    @Test
    void scheduleWithoutEndAtIsJudgedByStartAt() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-09-01T14:00:00Z");
        Schedule pastAllDay = schedules.save(Schedule.create(
                userId,
                new NewSchedule("past all-day", null, now.minusDays(1), null, true, "UTC", null, null, List.of())));
        Schedule futureAllDay = schedules.save(Schedule.create(
                userId,
                new NewSchedule("future all-day", null, now.plusDays(1), null, true, "UTC", null, null, List.of())));

        CursorPage<Schedule> page = listSchedules.list(userId, now, null, 20);

        assertThat(page.content()).extracting(Schedule::id).containsExactly(futureAllDay.id());
        assertThat(page.content()).extracting(Schedule::id).doesNotContain(pastAllDay.id());
    }

    /**
     * 목록 조회는 캘린더의 페이징 경로다. 총 개수를 쓰지 않으므로 매 호출마다 {@code COUNT(*)}를
     * 물리지 않는다 — 개수를 채우는 곳은 검색의 첫 페이지 하나뿐이다.
     */
    @Test
    void theListEndpointCarriesNoTotal() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        schedules.save(Schedule.create(userId, scheduleAt(startAt)));
        schedules.save(Schedule.create(userId, scheduleAt(startAt.plusDays(1))));

        CursorPage<Schedule> firstPage = listSchedules.list(userId, startAt, null, 1);
        CursorPage<Schedule> secondPage = listSchedules.list(userId, startAt, firstPage.nextCursor(), 1);

        assertThat(firstPage.totalElements()).isEmpty();
        assertThat(secondPage.totalElements()).isEmpty();
    }

    private static NewSchedule scheduleAt(OffsetDateTime startAt) {
        return new NewSchedule("title", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
