package com.jaeychoi.omnime.domain.schedule.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 여정은 날짜로만 잡는다 — 하루 종일, 반복 없음. 시각·반복이 붙어 와도 그 모양으로 접는다. */
class ScheduleItineraryShapeTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final String SEOUL = "Asia/Seoul";

    @Test
    void aTimedScheduleBecomesTheWholeDayInItsOwnTimezone() {
        Schedule timed = create(at("2026-10-03T14:00:00+09:00"), at("2026-10-03T16:00:00+09:00"), false);

        Schedule shaped = timed.asItinerary();

        assertTrue(shaped.allDay());
        assertEquals(at("2026-10-03T00:00:00+09:00"), shaped.startAt());
        assertEquals(at("2026-10-04T00:00:00+09:00"), shaped.endAt());
    }

    /** 하루 종일 일정은 마지막 날 다음 날 0시로 끝난다. 그 0시를 하루 더로 읽으면 여정이 하루씩 늘어난다. */
    @Test
    void anAllDayRangeEndingAtMidnightKeepsItsLastDay() {
        Schedule trip = create(at("2026-10-03T00:00:00+09:00"), at("2026-10-06T00:00:00+09:00"), true);

        Schedule shaped = trip.asItinerary();

        assertEquals(at("2026-10-03T00:00:00+09:00"), shaped.startAt());
        assertEquals(at("2026-10-06T00:00:00+09:00"), shaped.endAt());
        assertEquals(trip, shaped);
    }

    /** 날은 UTC가 아니라 일정의 시간대로 자른다. 서울의 10월 3일 새벽 1시는 UTC로 10월 2일이다. */
    @Test
    void theDayIsCutInTheSchedulesTimezone() {
        Schedule earlyMorning = create(at("2026-10-02T16:00:00Z"), at("2026-10-02T17:00:00Z"), false);

        Schedule shaped = earlyMorning.asItinerary();

        assertEquals(at("2026-10-03T00:00:00+09:00"), shaped.startAt());
        assertEquals(at("2026-10-04T00:00:00+09:00"), shaped.endAt());
    }

    @Test
    void anAllDayScheduleWithoutAnEndIsOneDay() {
        Schedule oneDay = create(at("2026-10-03T00:00:00+09:00"), null, true);

        Schedule shaped = oneDay.asItinerary();

        assertEquals(at("2026-10-04T00:00:00+09:00"), shaped.endAt());
    }

    /** 반복을 끄면 반복에 딸린 칸도 뜻을 잃는다. 남겨 두면 다시 반복을 켤 때 옛 끝 날이 되살아난다. */
    @Test
    void repetitionAndItsFieldsAreCleared() {
        Schedule weekly = Schedule.create(
                USER_ID,
                new NewSchedule(
                        "주말 나들이",
                        null,
                        at("2026-10-03T10:00:00+09:00"),
                        at("2026-10-03T18:00:00+09:00"),
                        false,
                        SEOUL,
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        at("2026-12-31T00:00:00+09:00"),
                        ExternalCalendarLink.none(),
                        List.of(6),
                        null,
                        List.of()));

        Schedule shaped = weekly.asItinerary();

        assertEquals(ScheduleRecurrence.NONE, shaped.recurrence());
        assertNull(shaped.recurrenceEndAt());
        assertEquals(List.of(), shaped.recurrenceWeekdays());
        assertEquals(at("2026-10-03T00:00:00+09:00"), shaped.startAt());
    }

    @Test
    void theRestIsLeftAlone() {
        Schedule timed = create(at("2026-10-03T14:00:00+09:00"), at("2026-10-05T11:00:00+09:00"), false);

        Schedule shaped = timed.asItinerary();

        assertEquals(timed.id(), shaped.id());
        assertEquals(timed.title(), shaped.title());
        assertEquals(timed.timezone(), shaped.timezone());
        assertEquals(at("2026-10-06T00:00:00+09:00"), shaped.endAt());
    }

    private static Schedule create(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        return Schedule.create(
                USER_ID, new NewSchedule("제주 여행", null, startAt, endAt, allDay, SEOUL, null, null, List.of()));
    }

    private static OffsetDateTime at(String value) {
        return OffsetDateTime.parse(value);
    }
}
