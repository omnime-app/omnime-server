package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 변경을 반영할 때 <b>벽시계 시각이 어느 시간대에서 읽히는지</b>를 고정한다.
 *
 * <p><b>왜 이 시험이 따로 있는가.</b> {@link ProposalScheduleMutatorTest}는 대상 일정의 {@code startAt}이
 * {@code +09:00}으로 들어 있다고 두고 짜여 있다. 운영에서는 그런 값이 오지 않는다 — {@code start_at}은
 * {@code timestamptz}라 <b>순간만</b> 저장되고, 읽어 올 때 오프셋은 언제나 UTC로 되돌아온다. 그
 * 일정이 어느 시간대에서 잡힌 것인지는 오프셋이 아니라 옆 칸의 {@code timezone}이 들고 있다.
 *
 * <p>그래서 여기 준비하는 대상은 전부 <b>UTC 오프셋 + {@code timezone} 컬럼</b> 모양이다. DB에서 막
 * 꺼낸 행과 같은 모양이어야 이 경로가 실제로 무엇을 받는지 드러난다.
 *
 * <p><b>재현하는 운영 버그.</b> KST 05:14에 "오늘 일정 오후 5시부터로 바꿔줘"라고 말한 사용자의 일정이
 * {@code 2026-09-05 17:00+00}, 즉 <b>9월 6일 새벽 2시 KST</b>로 옮겨졌다. 17:00이라는 벽시계 숫자는
 * 살아남았는데 그것을 얹은 시간대가 사용자의 것이 아니라 UTC였다. 정확히 아홉 시간이 밀린다.
 */
class ProposalScheduleMutatorTimezoneTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static final ZoneId UTC = ZoneId.of("UTC");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides occurrenceOverrides =
            new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new DeleteSchedule(schedules),
            null,
            null,
            occurrenceOverrides,
            new ReviseOccurrence(occurrenceOverrides),
            new CancelOccurrence(occurrenceOverrides),
            userId -> java.time.ZoneId.of("Asia/Seoul"),
            java.time.Clock.systemUTC(),
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor());

    // ---------------------------------------------------------------- 운영 버그 재현

    /**
     * <b>이 시험 하나가 버그의 증거다.</b> 9월 5일 KST에 있는 "청모"를 "오후 5시부터로" 옮기면 같은 날
     * 오후 5시 KST — 즉 {@code 2026-09-05T08:00Z} — 에 남아야 한다. 고치기 전에는
     * {@code 2026-09-05T17:00Z}(9월 6일 새벽 2시 KST)가 나왔다.
     */
    @Test
    void movingOnlyTheClockTimeLandsOnThatTimeInTheUsersZone() {
        // 2026-09-05 14:00 KST에 잡혀 있는 한 시간짜리 일정이 DB에서 이 모양으로 돌아온다.
        Schedule target = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-05T08:00Z").toInstant());
    }

    /** 같은 사실을 사용자가 보는 자리에서 다시 잰다. 서울 벽시계로 9월 5일 오후 5시여야 한다. */
    @Test
    void theMovedScheduleReadsAsFivePmOnTheSameSeoulDay() {
        Schedule target = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-05T17:00");
    }

    /** 날짜가 하루 밀리지 않는다. 운영에서 실제로 밀린 것이 이 값이다. */
    @Test
    void movingOnlyTheClockTimeKeepsTheSeoulDate() {
        Schedule target = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDate())
                .isEqualTo(LocalDate.of(2026, 9, 5));
    }

    /**
     * 종료 시각도 같은 변환을 지난다. 운영 행에서 {@code end_at}이 시작과 똑같이 아홉 시간 밀렸고 길이만
     * 한 시간으로 남아 있었다 — 길이는 맞고 자리가 틀렸다는 뜻이다.
     */
    @Test
    void theEndMovesWithTheStartAndKeepsItsLength() {
        Schedule target = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.endAt().atZoneSameInstant(SEOUL).toLocalDateTime()).isEqualTo("2026-09-05T18:00");
        assertThat(Duration.between(saved.startAt(), saved.endAt())).isEqualTo(Duration.ofHours(1));
    }

    // ---------------------------------------------------------------- 자정 경계

    /** 자정 직전. 23:30 KST는 그날의 마지막 30분이지 다음 날이 아니다. */
    @Test
    void aClockTimeJustBeforeMidnightStaysOnTheSameSeoulDay() {
        Schedule target = given(SEOUL, "2026-09-05T01:00Z", "2026-09-05T02:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(23, 30))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-05T23:30");
    }

    /** 자정 직후. 00:30 KST는 그날의 첫 30분이지 전날이 아니다. */
    @Test
    void aClockTimeJustAfterMidnightStaysOnTheSameSeoulDay() {
        Schedule target = given(SEOUL, "2026-09-05T01:00Z", "2026-09-05T02:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(0, 30))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-05T00:30");
    }

    /**
     * 대상이 <b>UTC 날짜와 서울 날짜가 서로 다른</b> 자리에 있을 때. 9월 6일 08:00 KST는 UTC로 9월 5일
     * 23:00이다. 시각만 바꾸는 변경은 서울 날짜인 9월 6일에 남아야 한다.
     */
    @Test
    void aScheduleWhoseUtcDateDiffersKeepsItsSeoulDate() {
        Schedule target = given(SEOUL, "2026-09-05T23:00Z", "2026-09-06T00:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(14, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-06T14:00");
    }

    /** 같은 자리에서 날짜만 옮기는 변경. UTC 날짜를 갈아 끼우면 하루가 어긋난다. */
    @Test
    void movingTheDateOfAScheduleWhoseUtcDateDiffersLandsOnTheStatedDay() {
        Schedule target = given(SEOUL, "2026-09-05T23:00Z", "2026-09-06T00:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 13))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-13T08:00");
    }

    // ---------------------------------------------------------------- 날짜만 / 시각만

    /** 날짜만 말한 변경은 대상의 벽시계 시각을 지킨다. */
    @Test
    void movingOnlyTheDateKeepsTheWallClockTime() {
        Schedule target = given(SEOUL, "2026-09-01T06:00Z", "2026-09-01T07:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 13))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-13T15:00");
    }

    /** 날짜만 말한 변경은 길이도 지킨다. */
    @Test
    void movingOnlyTheDateKeepsTheLength() {
        Schedule target = given(SEOUL, "2026-09-01T06:00Z", "2026-09-01T07:30Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 13))), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(Duration.between(saved.startAt(), saved.endAt())).isEqualTo(Duration.ofMinutes(90));
    }

    /** 시각만 말한 변경은 대상의 날짜를 지킨다. */
    @Test
    void movingOnlyTheClockTimeKeepsTheDate() {
        Schedule target = given(SEOUL, "2026-09-01T06:00Z", "2026-09-01T07:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(9, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-01T09:00");
    }

    /** 날짜와 시각을 함께 말하면 둘 다 간다. "내일로 옮기고 3시로"가 한 마디다. */
    @Test
    void aDateAndAClockTimeTogetherMoveBoth() {
        Schedule target = given(SEOUL, "2026-09-01T06:00Z", "2026-09-01T07:00Z");
        ScheduleDraft draft = draft(null, LocalDate.of(2026, 9, 13), null, LocalTime.of(9, 0));

        mutator.update(proposal(draft), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-13T09:00");
    }

    /** 상대 이동도 벽시계 시각을 지킨다. */
    @Test
    void shiftingDaysForwardKeepsTheWallClockTime() {
        Schedule target = given(SEOUL, "2026-09-05T23:00Z", "2026-09-06T00:00Z");

        mutator.update(proposal(shiftingDays(10)), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-16T08:00");
    }

    /** 하루 당기는 것도 마찬가지다. */
    @Test
    void shiftingDaysBackwardKeepsTheWallClockTime() {
        Schedule target = given(SEOUL, "2026-09-05T23:00Z", "2026-09-06T00:00Z");

        mutator.update(proposal(shiftingDays(-1)), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-05T08:00");
    }

    /** 시각까지 말한 변경은 그 값을 그대로 쓴다. 모델이 오프셋까지 실어 보낸 값이라 다시 매기지 않는다. */
    @Test
    void aFullStartAtIsTakenAsGiven() {
        Schedule target = given(SEOUL, "2026-09-01T06:00Z", "2026-09-01T07:00Z");
        OffsetDateTime newStartAt = OffsetDateTime.parse("2026-09-02T19:00+09:00");

        mutator.update(proposal(draft(newStartAt, null, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant()).isEqualTo(newStartAt.toInstant());
    }

    // ---------------------------------------------------------------- 서울이 아닌 시간대

    /** 뉴욕 사용자의 "오후 5시"는 뉴욕의 오후 5시다. 9월이라 서머타임이 걸려 {@code -04:00}이다. */
    @Test
    void aNewYorkScheduleTakesTheClockTimeInNewYork() {
        Schedule target = given(NEW_YORK, "2026-09-05T14:00Z", "2026-09-05T15:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-05T17:00-04:00").toInstant());
    }

    /** 뉴욕 일정의 날짜만 옮겨도 그곳의 벽시계 시각이 남는다. */
    @Test
    void movingTheDateOfANewYorkScheduleKeepsItsLocalClockTime() {
        Schedule target = given(NEW_YORK, "2026-09-05T14:00Z", "2026-09-05T15:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 20))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(NEW_YORK).toLocalDateTime())
                .isEqualTo("2026-09-20T10:00");
    }

    /**
     * UTC 사용자. 여기서는 고치기 전과 뒤가 같은 답을 내야 한다 — <b>UTC가 우연히 맞는 유일한 경우</b>라
     * 이 시험만으로는 버그가 드러나지 않는다는 사실 자체를 못 박아 둔다.
     */
    @Test
    void aUtcScheduleTakesTheClockTimeInUtc() {
        Schedule target = given(UTC, "2026-09-05T09:00Z", "2026-09-05T10:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-05T17:00Z").toInstant());
    }

    /** 남반구 서머타임. 1월의 시드니는 {@code +11:00}이다. */
    @Test
    void aSydneyScheduleTakesTheClockTimeInSydney() {
        Schedule target = given(ZoneId.of("Australia/Sydney"), "2026-01-14T22:00Z", "2026-01-14T23:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(17, 0))), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-01-15T17:00+11:00").toInstant());
    }

    // ---------------------------------------------------------------- 종일 일정

    /**
     * 종일 일정의 시작은 그 시간대의 자정이다. 서울 자정은 UTC로 전날 15:00이라, 날짜를 UTC에서 갈아
     * 끼우면 종일 일정이 통째로 하루 뒤로 간다.
     */
    @Test
    void movingAnAllDayScheduleLandsAtLocalMidnight() {
        Schedule target = allDay(SEOUL, "2026-09-04T15:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 13))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-13T00:00");
    }

    /** 상대 이동도 같다. 종일 일정은 며칠을 옮겨도 그 시간대의 자정에 붙어 있어야 한다. */
    @Test
    void shiftingAnAllDayScheduleKeepsItAtLocalMidnight() {
        Schedule target = allDay(SEOUL, "2026-09-04T15:00Z");

        mutator.update(proposal(shiftingDays(7)), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                .isEqualTo("2026-09-12T00:00");
    }

    /** 뉴욕의 종일 일정. 자정의 오프셋이 서울과 달라 같은 실수가 다른 모양으로 나온다. */
    @Test
    void movingAnAllDayNewYorkScheduleLandsAtLocalMidnight() {
        Schedule target = allDay(NEW_YORK, "2026-09-05T04:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 9, 20))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(NEW_YORK).toLocalDateTime())
                .isEqualTo("2026-09-20T00:00");
    }

    // ---------------------------------------------------------------- 서머타임

    /**
     * 서머타임이 끝나는 날을 건너뛰는 이동. 10월 20일 10:00 뉴욕({@code -04:00})을 11월 5일로 옮기면
     * 그날은 이미 표준시라 {@code -05:00}이 된다 — <b>벽시계 10시를 지키는 것이 옳다.</b> 오프셋을
     * 대상에서 그대로 베끼면 09:00으로 보인다.
     */
    @Test
    void movingAcrossTheEndOfDaylightSavingKeepsTheWallClockTime() {
        Schedule target = given(NEW_YORK, "2026-10-20T14:00Z", "2026-10-20T15:00Z");

        mutator.update(proposal(changingDate(LocalDate.of(2026, 11, 5))), target.id());

        OffsetDateTime saved = schedules.lastSaved().startAt();
        assertThat(saved.atZoneSameInstant(NEW_YORK).toLocalDateTime()).isEqualTo("2026-11-05T10:00");
        assertThat(saved.atZoneSameInstant(NEW_YORK).getOffset().getId()).isEqualTo("-05:00");
    }

    /** 서머타임이 시작하는 날을 건너뛰는 상대 이동도 벽시계를 지킨다. 3월 8일이 그 경계다. */
    @Test
    void shiftingAcrossTheStartOfDaylightSavingKeepsTheWallClockTime() {
        Schedule target = given(NEW_YORK, "2026-03-05T15:00Z", "2026-03-05T16:00Z");

        mutator.update(proposal(shiftingDays(7)), target.id());

        OffsetDateTime saved = schedules.lastSaved().startAt();
        assertThat(saved.atZoneSameInstant(NEW_YORK).toLocalDateTime()).isEqualTo("2026-03-12T10:00");
        assertThat(saved.atZoneSameInstant(NEW_YORK).getOffset().getId()).isEqualTo("-04:00");
    }

    /**
     * 서머타임이 시작하는 날 <b>없는 시각</b>을 말한 경우. 2026-03-08 뉴욕에는 02:30이 존재하지 않는다.
     * 여기서 예외가 나면 사용자는 "그 시각으로 못 옮긴다"는 말만 듣게 되므로, 존재하는 시각으로 밀어
     * 넣고 반영은 끝까지 간다.
     */
    @Test
    void aClockTimeThatDoesNotExistOnADaylightSavingDayIsPushedForward() {
        Schedule target = given(NEW_YORK, "2026-03-08T15:00Z", "2026-03-08T16:00Z");

        mutator.update(proposal(changingTimeOfDay(LocalTime.of(2, 30))), target.id());

        assertThat(schedules.lastSaved().startAt().atZoneSameInstant(NEW_YORK).toLocalDateTime())
                .isEqualTo("2026-03-08T03:30");
    }

    /**
     * 서머타임이 끝나는 날 <b>두 번 오는 시각</b>. 2026-11-01 뉴욕의 01:30은 EDT와 EST로 두 번 있다.
     * 어느 쪽이든 한 시간짜리 회의는 한 시간이어야 한다.
     */
    @Test
    void aMeetingKeepsItsLengthAcrossTheDaylightSavingOverlap() {
        Schedule target = given(NEW_YORK, "2026-10-25T14:00Z", "2026-10-25T15:00Z");

        mutator.update(proposal(draft(null, LocalDate.of(2026, 11, 1), null, LocalTime.of(1, 30))), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(Duration.between(saved.startAt(), saved.endAt())).isEqualTo(Duration.ofHours(1));
        assertThat(saved.startAt().atZoneSameInstant(NEW_YORK).toLocalTime()).isEqualTo(LocalTime.of(1, 30));
    }

    // ---------------------------------------------------------------- 건드리지 않는 것

    /** 시각을 말하지 않은 변경은 순간을 그대로 둔다. 시간대를 다시 읽는 일이 값을 흔들면 안 된다. */
    @Test
    void anUpdateWithNeitherTimeNorDateLeavesTheInstantAlone() {
        Schedule target = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");
        ScheduleDraft draft = new ScheduleDraft(
                "회의", null, null, null, null, null, null, "3층 회의실", null, null, null, null, null, null, null);

        mutator.update(proposal(draft), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.startAt().toInstant()).isEqualTo(target.startAt().toInstant());
        assertThat(saved.endAt().toInstant()).isEqualTo(target.endAt().toInstant());
    }

    /** 대상마다 제 시간대를 쓴다. 한 제안이 서울과 뉴욕 일정을 함께 가리킬 수 있다. */
    @Test
    void eachTargetIsMovedInItsOwnTimezone() {
        Schedule seoul = given(SEOUL, "2026-09-05T05:00Z", "2026-09-05T06:00Z");
        Schedule newYork = given(NEW_YORK, "2026-09-05T14:00Z", "2026-09-05T15:00Z");
        ScheduleProposal proposal = proposal(changingTimeOfDay(LocalTime.of(17, 0)));

        mutator.update(proposal, seoul.id());
        mutator.update(proposal, newYork.id());

        assertThat(schedules.saved())
                .satisfiesExactly(
                        first -> assertThat(
                                        first.startAt().atZoneSameInstant(SEOUL).toLocalDateTime())
                                .isEqualTo("2026-09-05T17:00"),
                        second -> assertThat(second.startAt()
                                        .atZoneSameInstant(NEW_YORK)
                                        .toLocalDateTime())
                                .isEqualTo("2026-09-05T17:00"));
    }

    // ---------------------------------------------------------------- 준비

    private static ScheduleDraft changingTimeOfDay(LocalTime timeOfDay) {
        return draft(null, null, null, timeOfDay);
    }

    private static ScheduleDraft changingDate(LocalDate date) {
        return draft(null, date, null, null);
    }

    private static ScheduleDraft shiftingDays(int days) {
        return draft(null, null, days, null);
    }

    private static ScheduleDraft draft(
            OffsetDateTime startAt, LocalDate date, Integer dateShiftDays, LocalTime timeOfDay) {
        return new ScheduleDraft(
                "청모",
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private static ScheduleProposal proposal(ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "오늘 일정 오후 5시부터로 바꿔줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    /**
     * DB에서 막 꺼낸 모양의 대상 하나. <b>{@code startAt}은 UTC 오프셋으로, 시간대는 옆 칸으로</b> 준다 —
     * {@code timestamptz}는 오프셋을 저장하지 않으므로 운영에서 오는 값이 정확히 이 모양이다.
     */
    private Schedule given(ZoneId timezone, String startAtUtc, String endAtUtc) {
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "청모",
                        null,
                        OffsetDateTime.parse(startAtUtc),
                        OffsetDateTime.parse(endAtUtc),
                        false,
                        timezone.getId(),
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    /** 종일 일정. 시작은 그 시간대의 자정이고, 끝은 하루 뒤 자정이다. */
    private Schedule allDay(ZoneId timezone, String startAtUtc) {
        OffsetDateTime startAt = OffsetDateTime.parse(startAtUtc);
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "휴가",
                        null,
                        startAt,
                        startAt.plusDays(1),
                        true,
                        timezone.getId(),
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }
}
