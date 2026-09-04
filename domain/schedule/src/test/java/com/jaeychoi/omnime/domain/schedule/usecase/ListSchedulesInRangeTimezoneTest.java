package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * "오늘"의 경계를 어느 시간대로 자르는가.
 *
 * <p>서버는 하루의 경계를 <b>스스로 정하지 않는다.</b> {@code GET /v1/schedules/range}는 {@code from}과
 * {@code to}를 오프셋이 붙은 시각으로 받고, 그것을 자른 것은 사용자의 달력을 그리는 클라이언트다.
 * 서버가 {@code users.timezone}을 읽어 다시 자르지 않는 이유는 사용자가 지금 보고 있는 달력의 시간대와
 * 프로필에 적힌 시간대가 같다는 보장이 없기 때문이다 — 여행 중에는 다르다.
 *
 * <p>그래서 이 파일이 못박는 것은 두 가지다. <b>하나,</b> 겹침 판정이 벽시계가 아니라 순간으로
 * 이루어져서 {@code from}/{@code to}에 실린 오프셋이 그대로 하루의 경계가 된다. <b>둘,</b> 같은 규칙이
 * 서울·UTC·뉴욕에서 똑같이 성립하고 DST로 하루가 23시간이나 25시간이 되어도 깨지지 않는다.
 *
 * <p>여기서 UTC로 자르면 무엇이 새는지도 함께 적어 둔다. 한국의 하루를 UTC 자정으로 자르면 새벽
 * 일정이 전날로 빠지고 다음 날 새벽 일정이 오늘로 끼어든다 — 실제로 사용자가 겪는 증상이다.
 */
class ListSchedulesInRangeTimezoneTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId UTC = ZoneId.of("UTC");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ListSchedulesInRange listSchedulesInRange = new ListSchedulesInRange(schedules);

    @Test
    void aScheduleAtHalfPastElevenAtNightBelongsToThatKoreanDay() {
        Schedule schedule = save(at(SEOUL, "2026-09-05T23:30"), 30);

        assertThat(idsIn(dayIn(SEOUL, "2026-09-05")))
                .as("KST 23:30은 아직 9월 5일이다")
                .containsExactly(schedule.id());
    }

    @Test
    void aScheduleAtHalfPastMidnightBelongsToThatKoreanDay() {
        Schedule schedule = save(at(SEOUL, "2026-09-05T00:30"), 30);

        assertThat(idsIn(dayIn(SEOUL, "2026-09-05")))
                .as("KST 00:30은 이미 9월 5일이다")
                .containsExactly(schedule.id());
    }

    /**
     * 한국의 하루를 UTC 자정으로 자르면 새벽 일정이 <b>전날로 샌다.</b> KST 00:30은 UTC로 전날
     * 15:30이라, UTC 기준 9월 5일에는 아예 들어오지 않는다.
     */
    @Test
    void cuttingTheKoreanDayAtUtcMidnightLosesTheEarlyMorning() {
        Schedule earlyMorning = save(at(SEOUL, "2026-09-05T00:30"), 30);

        assertThat(idsIn(dayIn(UTC, "2026-09-05")))
                .as("UTC로 자르면 KST 새벽 일정이 전날로 빠진다")
                .isEmpty();
        assertThat(idsIn(dayIn(SEOUL, "2026-09-05"))).containsExactly(earlyMorning.id());
    }

    /** 반대 방향으로도 샌다. 다음 날 KST 새벽 일정이 UTC 기준 오늘로 끼어든다. */
    @Test
    void cuttingTheKoreanDayAtUtcMidnightPullsInTomorrowsEarlyMorning() {
        Schedule tomorrowEarlyMorning = save(at(SEOUL, "2026-09-06T00:30"), 30);

        assertThat(idsIn(dayIn(UTC, "2026-09-05")))
                .as("UTC로 자르면 내일 새벽 일정이 오늘에 끼어든다")
                .containsExactly(tomorrowEarlyMorning.id());
        assertThat(idsIn(dayIn(SEOUL, "2026-09-05"))).isEmpty();
    }

    @Test
    void theSameRuleHoldsForANewYorkDay() {
        Schedule lateNight = save(at(NEW_YORK, "2026-09-05T23:30"), 30);
        Schedule earlyMorning = save(at(NEW_YORK, "2026-09-05T00:30"), 30);
        save(at(NEW_YORK, "2026-09-06T00:30"), 30);
        save(at(NEW_YORK, "2026-09-04T23:30"), 30);

        assertThat(idsIn(dayIn(NEW_YORK, "2026-09-05")))
                .as("경계는 뉴욕 자정이지 UTC 자정이 아니다")
                .containsExactlyInAnyOrder(lateNight.id(), earlyMorning.id());
    }

    @Test
    void theSameRuleHoldsForAUtcDay() {
        Schedule lateNight = save(at(UTC, "2026-09-05T23:30"), 30);
        Schedule earlyMorning = save(at(UTC, "2026-09-05T00:30"), 30);
        save(at(UTC, "2026-09-06T00:30"), 30);

        assertThat(idsIn(dayIn(UTC, "2026-09-05"))).containsExactlyInAnyOrder(lateNight.id(), earlyMorning.id());
    }

    /**
     * <b>겹침 판정은 벽시계가 아니라 순간으로 한다.</b> 같은 순간을 어느 오프셋으로 적어 보내든 같은
     * 하루가 나와야 한다 — 그러지 않으면 클라이언트가 {@code Z}로 정규화해 보내는지 로컬 오프셋으로
     * 보내는지에 따라 달력이 달라진다.
     */
    @Test
    void theSameInstantWrittenWithADifferentOffsetCutsTheSameDay() {
        Schedule inside = save(at(SEOUL, "2026-09-05T09:00"), 60);

        List<UUID> writtenInSeoulOffset = idsIn(dayIn(SEOUL, "2026-09-05"));
        List<UUID> writtenInUtcOffset = idsIn(new Range(
                dayIn(SEOUL, "2026-09-05").from().withOffsetSameInstant(java.time.ZoneOffset.UTC),
                dayIn(SEOUL, "2026-09-05").to().withOffsetSameInstant(java.time.ZoneOffset.UTC)));

        assertThat(writtenInSeoulOffset).containsExactly(inside.id());
        assertThat(writtenInUtcOffset).isEqualTo(writtenInSeoulOffset);
    }

    /**
     * 종일 일정은 그 날 00:00에 시작하고 끝을 적지 않는다. 기간의 {@code from}과 시작이 <b>정확히
     * 같아서</b>, 겹침을 "끝이 {@code from}보다 뒤인가"로만 보면 자기 날짜의 조회에서 통째로 빠진다.
     */
    @Test
    void anAllDayScheduleCoversExactlyItsOwnKoreanDay() {
        Schedule allDay = saveAllDay(at(SEOUL, "2026-09-05T00:00"));

        assertThat(idsIn(dayIn(SEOUL, "2026-09-05")))
                .as("종일 일정은 자기 날짜의 조회에 반드시 들어온다")
                .containsExactly(allDay.id());
    }

    @Test
    void anAllDayScheduleDoesNotLeakIntoTheNeighbouringKoreanDays() {
        saveAllDay(at(SEOUL, "2026-09-05T00:00"));

        assertThat(idsIn(dayIn(SEOUL, "2026-09-04"))).isEmpty();
        assertThat(idsIn(dayIn(SEOUL, "2026-09-06"))).isEmpty();
    }

    /** 끝을 명시한 종일 일정은 다음 날 00:00에서 끝난다. 기간이 {@code [from, to)}라 하루에만 걸린다. */
    @Test
    void anAllDayScheduleWithAnExplicitEndStillCoversExactlyOneDay() {
        Schedule allDay = save(at(SEOUL, "2026-09-05T00:00"), 24 * 60);

        assertThat(idsIn(dayIn(SEOUL, "2026-09-05"))).containsExactly(allDay.id());
        assertThat(idsIn(dayIn(SEOUL, "2026-09-06")))
                .as("다음 날 00:00에 끝나는 일정은 다음 날에 겹치지 않는다")
                .isEmpty();
    }

    /** 종일 일정을 UTC 자정으로 자르면 <b>이틀에 걸쳐</b> 보인다. KST 00:00은 UTC 전날 15:00이다. */
    @Test
    void cuttingAllDayAtUtcMidnightSmearsItAcrossTwoDays() {
        Schedule allDay = save(at(SEOUL, "2026-09-05T00:00"), 24 * 60);

        assertThat(idsIn(dayIn(UTC, "2026-09-04"))).containsExactly(allDay.id());
        assertThat(idsIn(dayIn(UTC, "2026-09-05"))).containsExactly(allDay.id());
    }

    /**
     * 뉴욕의 2026-03-08은 02:00에 시계를 한 시간 앞당겨 <b>23시간</b>이다. 하루를 24시간으로 가정하고
     * {@code from.plusDays(1)}로 자르면 다음 날 00:30 일정이 오늘로 끼어든다.
     */
    @Test
    void theSpringForwardDayIsTwentyThreeHoursLongAndStillOneDay() {
        Schedule beforeTheJump = save(at(NEW_YORK, "2026-03-08T01:30"), 15);
        Schedule afterTheJump = save(at(NEW_YORK, "2026-03-08T03:30"), 15);
        Schedule lateNight = save(at(NEW_YORK, "2026-03-08T23:30"), 15);
        save(at(NEW_YORK, "2026-03-09T00:30"), 15);

        Range day = dayIn(NEW_YORK, "2026-03-08");

        assertThat(java.time.Duration.between(day.from(), day.to()))
                .as("봄에 시계를 앞당기는 날은 23시간이다")
                .isEqualTo(java.time.Duration.ofHours(23));
        assertThat(idsIn(day)).containsExactlyInAnyOrder(beforeTheJump.id(), afterTheJump.id(), lateNight.id());
    }

    /**
     * 뉴욕의 2026-11-01은 02:00에 시계를 한 시간 되돌려 <b>25시간</b>이다. 01:30이 EDT와 EST로 두 번
     * 오고, 둘 다 같은 하루에 들어와야 한다.
     */
    @Test
    void theFallBackDayIsTwentyFiveHoursLongAndHoldsBothOneThirties() {
        Schedule firstOneThirty = save(OffsetDateTime.parse("2026-11-01T01:30-04:00"), 15);
        Schedule secondOneThirty = save(OffsetDateTime.parse("2026-11-01T01:30-05:00"), 15);

        Range day = dayIn(NEW_YORK, "2026-11-01");

        assertThat(java.time.Duration.between(day.from(), day.to()))
                .as("가을에 시계를 되돌리는 날은 25시간이다")
                .isEqualTo(java.time.Duration.ofHours(25));
        assertThat(idsIn(day))
                .as("한 번 온 01:30과 두 번째 01:30이 모두 같은 하루다")
                .containsExactlyInAnyOrder(firstOneThirty.id(), secondOneThirty.id());
    }

    @Test
    void theHourRepeatedByTheFallBackDoesNotLeakIntoTheNextDay() {
        save(OffsetDateTime.parse("2026-11-01T01:30-05:00"), 15);

        assertThat(idsIn(dayIn(NEW_YORK, "2026-11-02")))
                .as("두 번째 01:30은 여전히 11월 1일이다")
                .isEmpty();
    }

    /** DST 전환을 가로지르는 한 달 조회도 그대로 성립한다. 앱이 실제로 부르는 모양이다. */
    @Test
    void aMonthGridSpanningADstTransitionIsAccepted() {
        Schedule inside = save(at(NEW_YORK, "2026-03-08T12:00"), 60);

        Range march = new Range(
                ZonedDateTime.parse("2026-03-01T00:00:00-05:00").toOffsetDateTime(),
                ZonedDateTime.parse("2026-04-01T00:00:00-04:00").toOffsetDateTime());

        assertThatCode(() -> listSchedulesInRange.list(USER_ID, march.from(), march.to()))
                .doesNotThrowAnyException();
        assertThat(idsIn(march)).containsExactly(inside.id());
    }

    /**
     * 기간 상한은 <b>24시간짜리 날 400개</b>로 잰다. 로컬 달력의 400일이 아니라서, 양 끝의 오프셋이
     * 다르면 로컬로는 꼭 400일인 기간이 한 시간 넘쳐 거절될 수 있다.
     *
     * <p>이것을 계약으로 못박지 않는 이유는 이 값이 <b>보호 장치</b>이기 때문이다 — 400일은 어떤 달력
     * 화면보다도 넉넉하고, 여기서 걸리는 요청은 화면을 그리는 요청이 아니다. 다만 상한이 재는 단위가
     * 무엇인지는 남겨 둔다.
     */
    @Test
    void theRangeCapCountsTwentyFourHourDaysNotLocalCalendarDays() {
        OffsetDateTime from = OffsetDateTime.parse("2026-10-20T00:00:00-04:00");
        OffsetDateTime fourHundredLocalDaysLater = ZonedDateTime.parse("2026-10-20T00:00:00-04:00")
                .withZoneSameInstant(NEW_YORK)
                .plusDays(ListSchedulesInRange.MAX_RANGE_DAYS)
                .toOffsetDateTime();

        assertThat(fourHundredLocalDaysLater.getOffset().getTotalSeconds())
                .as("이 400일의 끝은 EST라 시작(EDT)과 오프셋이 다르다")
                .isNotEqualTo(from.getOffset().getTotalSeconds());
        assertThatThrownBy(() -> listSchedulesInRange.list(USER_ID, from, fourHundredLocalDaysLater))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
    }

    /** 하루의 길이가 23시간이어도 {@code to}는 {@code from} 뒤라 빈 기간으로 거절되지 않는다. */
    @Test
    void aTwentyThreeHourDayIsStillAValidRange() {
        Range day = dayIn(NEW_YORK, "2026-03-08");

        assertThatCode(() -> listSchedulesInRange.list(USER_ID, day.from(), day.to()))
                .doesNotThrowAnyException();
    }

    private record Range(OffsetDateTime from, OffsetDateTime to) {}

    /** 그 시간대의 하루 {@code [00:00, 다음 날 00:00)}. DST가 있는 날은 23시간이거나 25시간이다. */
    private static Range dayIn(ZoneId zone, String isoDate) {
        ZonedDateTime start = java.time.LocalDate.parse(isoDate).atStartOfDay(zone);
        return new Range(
                start.toOffsetDateTime(),
                start.toLocalDate().plusDays(1).atStartOfDay(zone).toOffsetDateTime());
    }

    private static OffsetDateTime at(ZoneId zone, String isoLocalDateTime) {
        return java.time.LocalDateTime.parse(isoLocalDateTime).atZone(zone).toOffsetDateTime();
    }

    private List<UUID> idsIn(Range range) {
        return listSchedulesInRange.list(USER_ID, range.from(), range.to()).stream()
                .map(Schedule::id)
                .toList();
    }

    private Schedule save(OffsetDateTime startAt, int lengthMinutes) {
        return schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "제목",
                        null,
                        startAt,
                        startAt.plusMinutes(lengthMinutes),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of())));
    }

    private Schedule saveAllDay(OffsetDateTime startAt) {
        return schedules.save(Schedule.create(
                USER_ID, new NewSchedule("종일", null, startAt, null, true, "Asia/Seoul", null, null, List.of())));
    }
}
