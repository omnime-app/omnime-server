package com.jaeychoi.omnime.domain.schedule.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 미리 알림 시각이 시간대에 흔들리지 않는다는 계약.
 *
 * <p>서버는 알림 시각을 <b>계산하지 않는다.</b> 저장하는 것은 "시작 몇 분 전"이라는 정수뿐이고, 기기에
 * 알림을 거는 것은 앱이다. 그 정수는 <b>순간에서 빼는 분</b>이지 벽시계에서 빼는 분이 아니다 —
 * 그래서 시간대가 무엇이든, DST로 하루가 25시간이 되든 같은 값이 같은 순간을 가리킨다.
 *
 * <p>이 구분이 눈에 보이는 자리가 DST 전환 다음 날이다. 25시간짜리 날 다음의 09:00 일정에서 1440분
 * (24시간) 전은 <b>전날 09:00이 아니라 10:00</b>이다. 사람에게는 뜻밖이지만 이것이 정의대로다.
 */
class ScheduleReminderTimezoneTest {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Test
    void aReminderIsMinutesBeforeTheInstantSoItSurvivesAnyOffsetTheScheduleIsWrittenWith() {
        Schedule inSeoulOffset = schedule(OffsetDateTime.parse("2026-09-05T17:00:00+09:00"), List.of(30));
        Schedule sameInstantInUtc = schedule(OffsetDateTime.parse("2026-09-05T08:00:00Z"), List.of(30));

        assertThat(fireAt(inSeoulOffset, 30).toInstant())
                .as("같은 순간의 일정이면 오프셋이 달라도 같은 순간에 울린다")
                .isEqualTo(fireAt(sameInstantInUtc, 30).toInstant());
    }

    @Test
    void aTwentyFourHourReminderCrossingAFallBackLandsAnHourLaterOnTheWallClock() {
        Schedule onTheLongDay = schedule(OffsetDateTime.parse("2026-11-01T09:00:00-05:00"), List.of(24 * 60));

        OffsetDateTime firesAt = fireAt(onTheLongDay, 24 * 60);

        assertThat(firesAt.atZoneSameInstant(NEW_YORK).toLocalDateTime())
                .as("사이에 낀 11월 1일이 25시간이라 24시간 전은 전날 09:00이 아니라 10:00이다")
                .isEqualTo(java.time.LocalDateTime.parse("2026-10-31T10:00"));
    }

    @Test
    void aTwentyFourHourReminderCrossingASpringForwardLandsAnHourEarlierOnTheWallClock() {
        Schedule onTheShortDay = schedule(OffsetDateTime.parse("2026-03-08T09:00:00-04:00"), List.of(24 * 60));

        OffsetDateTime firesAt = fireAt(onTheShortDay, 24 * 60);

        assertThat(firesAt.atZoneSameInstant(NEW_YORK).toLocalDateTime())
                .as("사이에 낀 3월 8일 새벽이 한 시간 사라져 24시간 전은 전날 09:00이 아니라 08:00이다")
                .isEqualTo(java.time.LocalDateTime.parse("2026-03-07T08:00"));
    }

    @Test
    void aSameDayReminderIsUnaffectedByTheZoneTheScheduleBelongsTo() {
        Schedule seoul = schedule(OffsetDateTime.parse("2026-09-05T17:00:00+09:00"), List.of(15), SEOUL);
        Schedule newYork = schedule(OffsetDateTime.parse("2026-09-05T17:00:00-04:00"), List.of(15), NEW_YORK);

        assertThat(fireAt(seoul, 15).atZoneSameInstant(SEOUL).toLocalTime())
                .isEqualTo(java.time.LocalTime.parse("16:45"));
        assertThat(fireAt(newYork, 15).atZoneSameInstant(NEW_YORK).toLocalTime())
                .as("두 시간대에서 같은 규칙이다 — 벽시계로 15분 전")
                .isEqualTo(java.time.LocalTime.parse("16:45"));
    }

    /** 오프셋 목록은 저장 순서를 지키고 중복만 걷어낸다. 시간대와는 아무 상관이 없다. */
    @Test
    void reminderOffsetsCarryNoTimezoneOfTheirOwn() {
        Schedule schedule = schedule(OffsetDateTime.parse("2026-09-05T17:00:00+09:00"), List.of(10, 60, 10));

        assertThat(schedule.reminderMinutesBeforeList()).containsExactly(10, 60);
    }

    private static OffsetDateTime fireAt(Schedule schedule, int minutesBefore) {
        return schedule.startAt().minusMinutes(minutesBefore);
    }

    private static Schedule schedule(OffsetDateTime startAt, List<Integer> reminders) {
        return schedule(startAt, reminders, NEW_YORK);
    }

    private static Schedule schedule(OffsetDateTime startAt, List<Integer> reminders, ZoneId zone) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule("제목", null, startAt, startAt.plusHours(1), false, zone.getId(), null, null, reminders));
    }
}
