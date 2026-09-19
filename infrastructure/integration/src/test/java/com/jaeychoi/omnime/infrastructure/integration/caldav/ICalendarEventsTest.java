package com.jaeychoi.omnime.infrastructure.integration.caldav;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;

class ICalendarEventsTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Test
    void readsATimedEventInItsOwnTimezone() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VCALENDAR
                BEGIN:VEVENT
                UID:booking-1@naver
                SUMMARY:OO헤어 강남점
                LOCATION:서울 강남구 테헤란로 1\\, 2층
                DESCRIPTION:예약번호 1234\\n커트
                DTSTART;TZID=Asia/Seoul:20260927T140000
                DTEND;TZID=Asia/Seoul:20260927T150000
                END:VEVENT
                END:VCALENDAR
                """);

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.id()).isEqualTo("/calendar/booking/1.ics");
            assertThat(event.version()).isEqualTo("\"etag-1\"");
            assertThat(event.title()).isEqualTo("OO헤어 강남점");
            assertThat(event.location()).isEqualTo("서울 강남구 테헤란로 1, 2층");
            assertThat(event.description()).isEqualTo("예약번호 1234\n커트");
            assertThat(event.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T14:00:00+09:00"));
            assertThat(event.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T15:00:00+09:00"));
            assertThat(event.allDay()).isFalse();
            assertThat(event.timezone()).isEqualTo("Asia/Seoul");
            assertThat(event.cancelled()).isFalse();
        });
    }

    @Test
    void utcTimesKeepTheInstantButShowTheDefaultZone() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:u
                SUMMARY:치과
                DTSTART:20260927T050000Z
                DURATION:PT30M
                END:VEVENT
                """);

        assertThat(events.getFirst().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T14:00:00+09:00"));
        assertThat(events.getFirst().endAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T14:30:00+09:00"));
    }

    @Test
    void aOneDayAllDayEventHasNoEnd() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:u
                SUMMARY:숙소
                DTSTART;VALUE=DATE:20261003
                DTEND;VALUE=DATE:20261004
                END:VEVENT
                """);

        assertThat(events.getFirst().allDay()).isTrue();
        assertThat(events.getFirst().startAt()).isEqualTo(OffsetDateTime.parse("2026-10-03T00:00:00+09:00"));
        assertThat(events.getFirst().endAt()).isNull();
    }

    @Test
    void unfoldsLongLinesAndIgnoresAlarmDescriptions() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:u
                SUMMARY:아주 긴 제목이
                  이어진다
                DTSTART;TZID=Asia/Seoul:20260927T140000
                BEGIN:VALARM
                DESCRIPTION:알림
                END:VALARM
                END:VEVENT
                """);

        assertThat(events.getFirst().title()).isEqualTo("아주 긴 제목이 이어진다");
        assertThat(events.getFirst().description()).isNull();
    }

    @Test
    void marksCancelledEventsAndSkipsRecurrenceOverrides() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:u
                SUMMARY:취소된 예약
                STATUS:CANCELLED
                DTSTART;TZID=Asia/Seoul:20260927T140000
                END:VEVENT
                BEGIN:VEVENT
                UID:u
                RECURRENCE-ID;TZID=Asia/Seoul:20261004T140000
                SUMMARY:예외 회차
                DTSTART;TZID=Asia/Seoul:20261004T150000
                END:VEVENT
                """);

        assertThat(events).singleElement().extracting(RemoteEvent::cancelled).isEqualTo(true);
    }

    @Test
    void unknownTimezonesFallBackAndUnreadableDatesAreSkipped() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:a
                SUMMARY:이상한 시간대
                DTSTART;TZID="Korea Standard Time":20260927T140000
                END:VEVENT
                BEGIN:VEVENT
                UID:b
                SUMMARY:깨진 날짜
                DTSTART:2026-09-27
                END:VEVENT
                """);

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.timezone()).isEqualTo("Asia/Seoul");
            assertThat(event.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T14:00:00+09:00"));
        });
    }

    @Test
    void theResourceAddressIsTheIdEvenWithoutAUid() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                SUMMARY:UID 없음
                DTSTART;TZID=Asia/Seoul:20260927T140000
                END:VEVENT
                """);

        assertThat(events.getFirst().id()).isEqualTo("/calendar/booking/1.ics");
    }

    @Test
    void anUnreadableFirstEventFallsThroughToTheNextOne() {
        List<RemoteEvent> events = parse(
                """
                BEGIN:VEVENT
                UID:b
                SUMMARY:깨진 날짜
                DTSTART:2026-09-27
                END:VEVENT
                BEGIN:VEVENT
                UID:c
                SUMMARY:읽히는 것
                DTSTART;TZID=Asia/Seoul:20260927T140000
                END:VEVENT
                """);

        assertThat(events).singleElement().extracting(RemoteEvent::title).isEqualTo("읽히는 것");
    }

    /** 리소스 하나의 대표 이벤트만 나온다. 목록 모양을 유지해 시험이 "하나"와 "없음"을 같은 식으로 본다. */
    private static List<RemoteEvent> parse(String ics) {
        return ICalendarEvents.parse(ics, "/calendar/booking/1.ics", "\"etag-1\"", SEOUL).stream()
                .toList();
    }
}
