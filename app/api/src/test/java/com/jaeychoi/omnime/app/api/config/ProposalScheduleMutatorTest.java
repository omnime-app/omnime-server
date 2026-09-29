package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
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
 * 수락된 변경이 확정 일정에 어떻게 얹히는지. <b>여기서 지키는 것은 "날짜만 바뀌는 변경"이다.</b>
 *
 * <p>"9월 13일로 옮겨"에는 시각이 없다. 없는 이유는 모델이 못 읽어서가 아니라 <b>시각이 바뀌지 않기
 * 때문</b>이고, 그 시각을 아는 것은 사용자 달력을 보지 못하는 모델이 아니라 대상 일정 자신이다.
 * 그래서 초안은 날짜만 싣고({@code newDate}), 시각은 이 클래스가 대상에서 읽어 얹는다.
 */
class ProposalScheduleMutatorTest {

    private static final UUID USER_ID = UUID.randomUUID();

    /** 9월 1일 화요일 오후 3시, 한 시간짜리 회의. 서울 오프셋이라 UTC로 옮겨지면 눈에 띈다. */
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T15:00+09:00");

    private static final OffsetDateTime END_AT = OffsetDateTime.parse("2026-09-01T16:00+09:00");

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

    /** 날짜만 말한 변경은 대상의 시각을 지킨다. 오후 3시 회의는 옮겨진 날에도 오후 3시다. */
    @Test
    void movingOnlyTheDateKeepsTheTargetsClockTime() {
        Schedule target = given(START_AT, END_AT);

        mutator.update(proposalMoving(null, LocalDate.of(2026, 9, 13)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T15:00+09:00"));
    }

    /**
     * 오프셋도 대상의 것을 그대로 지킨다. 서버 시간대나 UTC로 다시 매기면 서울 오후 3시가 사용자에게
     * 다른 시각으로 보인다.
     */
    @Test
    void movingOnlyTheDateKeepsTheTargetsOffset() {
        Schedule target = given(START_AT, END_AT);

        mutator.update(proposalMoving(null, LocalDate.of(2026, 9, 13)), target.id());

        assertThat(schedules.lastSaved().startAt().getOffset()).isEqualTo(START_AT.getOffset());
    }

    /** 종료 시각을 말해 주지 않은 변경은 길이를 지킨다. 날짜만 바뀐 경우에도 마찬가지다. */
    @Test
    void movingOnlyTheDateKeepsTheTargetsLength() {
        Schedule target = given(START_AT, START_AT.plusMinutes(90));

        mutator.update(proposalMoving(null, LocalDate.of(2026, 9, 13)), target.id());

        assertThat(schedules.lastSaved().endAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T16:30+09:00"));
    }

    /** 시각까지 말한 변경은 그 시각으로 간다. 날짜만 주는 길이 열렸다고 이쪽이 달라지지 않는다. */
    @Test
    void anUpdateThatNamesAClockTimeMovesToThatTime() {
        Schedule target = given(START_AT, END_AT);
        OffsetDateTime newStartAt = OffsetDateTime.parse("2026-09-02T19:00+09:00");

        mutator.update(proposalMoving(newStartAt, null), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(newStartAt);
    }

    /**
     * 둘 다 오면 {@code startAt}이 이긴다 — 시각까지 말한 쪽이 더 구체적이다. 지시문은 둘을 함께 내지
     * 않게 하지만 모델이 지킨다는 보장은 없다.
     */
    @Test
    void aFullTimeOutranksADateWhenBothArrive() {
        Schedule target = given(START_AT, END_AT);
        OffsetDateTime newStartAt = OffsetDateTime.parse("2026-09-02T19:00+09:00");

        mutator.update(proposalMoving(newStartAt, LocalDate.of(2026, 9, 13)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(newStartAt);
    }

    /** 대상마다 따로 계산하므로 여러 일정을 함께 옮겨도 각자 제 시각과 제 길이를 지킨다. */
    @Test
    void eachTargetKeepsItsOwnTimeAndLength() {
        Schedule morning =
                given(OffsetDateTime.parse("2026-09-01T09:00+09:00"), OffsetDateTime.parse("2026-09-01T09:30+09:00"));
        Schedule evening =
                given(OffsetDateTime.parse("2026-09-01T20:00+09:00"), OffsetDateTime.parse("2026-09-01T22:00+09:00"));
        ScheduleProposal proposal = proposalMoving(null, LocalDate.of(2026, 9, 13));

        mutator.update(proposal, morning.id());
        mutator.update(proposal, evening.id());

        assertThat(schedules.saved())
                .satisfiesExactly(
                        first -> {
                            assertThat(first.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T09:00+09:00"));
                            assertThat(first.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T09:30+09:00"));
                        },
                        second -> {
                            assertThat(second.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T20:00+09:00"));
                            assertThat(second.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-13T22:00+09:00"));
                        });
    }

    /** 장소만 바뀐 변경은 시각을 건드리지 않는다. 날짜도 시각도 없으면 옮길 것이 없다. */
    @Test
    void anUpdateWithNeitherTimeNorDateLeavesTheScheduleWhereItIs() {
        Schedule target = given(START_AT, END_AT);
        ScheduleDraft draft = new ScheduleDraft(
                "회의", null, null, null, null, null, null, "3층 회의실", null, null, null, null, null, null, null);

        mutator.update(proposal(draft), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(START_AT);
        assertThat(schedules.lastSaved().endAt()).isEqualTo(END_AT);
        assertThat(schedules.lastSaved().location()).isEqualTo("3층 회의실");
    }

    /**
     * 종일 일정에 시각만 말하면("1시로") 종일이 풀리고 한 시간짜리가 된다. 길이(하루)를 지키면 1시~다음 날 1시가 되고, 종일도
     * 그대로 남아 이틀에 걸친 종일로 보였다(2026-09-29 운영에서 실제로 일어남).
     */
    @Test
    void aClockTimeOnAnAllDayScheduleMakesItAnHourLong() {
        Schedule target = givenAllDay(LocalDate.of(2026, 9, 30));

        mutator.update(proposal(atClock(java.time.LocalTime.of(13, 0), null)), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.allDay()).isFalse();
        assertThat(saved.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-30T13:00+09:00"));
        assertThat(saved.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-30T14:00+09:00"));
    }

    /** 끝까지 말했으면 그 끝이다. */
    @Test
    void aClockTimeOnAnAllDayScheduleKeepsTheEndItNamed() {
        Schedule target = givenAllDay(LocalDate.of(2026, 9, 30));
        OffsetDateTime end = OffsetDateTime.parse("2026-09-30T15:30+09:00");

        mutator.update(proposal(atClock(java.time.LocalTime.of(13, 0), end)), target.id());

        assertThat(schedules.lastSaved().allDay()).isFalse();
        assertThat(schedules.lastSaved().endAt()).isEqualTo(end);
    }

    /** 날짜만 옮기면 종일은 종일이고 하루 길이도 그대로다. */
    @Test
    void movingOnlyTheDateKeepsAnAllDayScheduleAllDay() {
        Schedule target = givenAllDay(LocalDate.of(2026, 9, 30));

        mutator.update(proposalMoving(null, LocalDate.of(2026, 10, 3)), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.allDay()).isTrue();
        assertThat(saved.startAt()).isEqualTo(OffsetDateTime.parse("2026-10-03T00:00+09:00"));
        assertThat(saved.endAt()).isEqualTo(OffsetDateTime.parse("2026-10-04T00:00+09:00"));
    }

    private static ScheduleDraft atClock(java.time.LocalTime time, OffsetDateTime endAt) {
        return new ScheduleDraft(
                "회의", null, null, null, time, endAt, null, null, null, null, null, null, null, null, null);
    }

    /** 그날 하루 종일. 앱과 같이 그날 0시부터 다음 날 0시까지로 저장한다. */
    private Schedule givenAllDay(LocalDate day) {
        OffsetDateTime start =
                day.atStartOfDay(java.time.ZoneId.of("Asia/Seoul")).toOffsetDateTime();
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "치과",
                        null,
                        start,
                        start.plusDays(1),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    private static ScheduleProposal proposalMoving(OffsetDateTime startAt, LocalDate newDate) {
        return proposal(new ScheduleDraft(
                "회의", startAt, newDate, null, null, null, null, null, null, null, null, null, null, null, null));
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
                        "회의 9월 13일로 옮겨줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    /** 옮길 대상 하나. 준비한 것이지 코드가 저장한 것이 아니므로 저장 기록에는 남지 않는다. */
    private Schedule given(OffsetDateTime startAt, OffsetDateTime endAt) {
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "주간 팀 회의",
                        null,
                        startAt,
                        endAt,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }
}
