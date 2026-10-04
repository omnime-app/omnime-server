package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 지운 일정을 되살렸을 때 지운 일정과 같아야 한다. 다른 것은 id와 외부 캘린더 짝뿐이다. */
class ScheduleCopyArchiveTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-25T10:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleStepChecks stepChecks = new InMemoryScheduleStepChecks();
    private final InMemoryCourseStops courseStops = new InMemoryCourseStops();

    private final ScheduleCopyArchive archive = new ScheduleCopyArchive(
            schedules,
            steps,
            completions,
            categories,
            Clock.fixed(NOW, ZoneOffset.UTC),
            overrides,
            stepChecks,
            new RestoreOccurrence(overrides),
            userId -> ZoneId.of("Asia/Seoul"),
            courseStops);

    @Test
    void restoresEverythingTheScheduleHadUnderANewId() {
        ScheduleCategory study =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "스터디", "#6366F2", CategoryType.TODO, 0));
        Schedule original = schedules.save(Schedule.createFromInterpretation(
                USER_ID,
                new NewSchedule(
                        "주간 스터디",
                        "3장까지 읽기",
                        START_AT,
                        START_AT.plusHours(2),
                        false,
                        "Asia/Seoul",
                        "강남역",
                        "#FF0000",
                        study.id(),
                        List.of(30, 0),
                        ScheduleRecurrence.WEEKLY,
                        START_AT.plusWeeks(8),
                        new ExternalCalendarLink("apple", "event-1"),
                        List.of(3, 5)),
                UUID.randomUUID(),
                new ScheduleOrigin("slack", "C-STUDY", "스터디방", "m-1")));
        OffsetDateTime doneAt = OffsetDateTime.parse("2026-09-24T09:00:00Z");
        steps.replace(
                original.id(),
                List.of(
                        new ScheduleStep(UUID.randomUUID(), "자료 모으기", 0, doneAt),
                        new ScheduleStep(UUID.randomUUID(), "발표 연습", 1, null)));
        completions.complete(original.id(), LocalDate.of(2026, 9, 18), NOW);

        CancelledSchedule copy = archive.copyOf(USER_ID, original.id());
        schedules.deleteById(original.id());
        UUID restoredId = archive.restore(USER_ID, copy);

        Schedule restored = schedules.findByIdAndUserId(restoredId, USER_ID).orElseThrow();
        assertThat(restoredId).isNotEqualTo(original.id());
        assertThat(restored)
                .usingRecursiveComparison()
                .ignoringFields("id", "externalCalendar")
                .isEqualTo(original);
        assertThat(restored.externalCalendar().isPresent())
                .as("기기 캘린더 짝은 앱 동기화가 다시 만든다")
                .isFalse();
        assertThat(restored.source()).isEqualTo(ScheduleSource.AI);
        assertThat(steps.of(restoredId))
                .extracting(ScheduleStep::title, ScheduleStep::doneAt)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("자료 모으기", doneAt),
                        org.assertj.core.groups.Tuple.tuple("발표 연습", null));
        assertThat(completions.datesSince(restoredId, LocalDate.of(1900, 1, 1)))
                .containsExactly(LocalDate.of(2026, 9, 18));
    }

    /** 여정의 코스도 함께 되살린다. 적은 때가 그대로라 시간 미정 줄의 차례도 같다. */
    @Test
    void restoresTheItineraryCourse() {
        Schedule trip = schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "제주 여행", null, START_AT, START_AT.plusDays(2), true, "Asia/Seoul", null, null, List.of())));
        LocalDate day = START_AT.atZoneSameInstant(ZoneId.of("Asia/Seoul")).toLocalDate();
        OffsetDateTime written = OffsetDateTime.parse("2026-09-20T00:00:00Z");
        courseStops.add(
                trip.id(),
                List.of(
                        new CourseStop(UUID.randomUUID(), day, LocalTime.of(11, 0), "새별오름", "애월", null, written),
                        new CourseStop(UUID.randomUUID(), day, null, "편의점", null, "물", written.plusSeconds(1)),
                        new CourseStop(UUID.randomUUID(), day, null, "주유소", null, null, written.plusSeconds(2))));

        CancelledSchedule copy = archive.copyOf(USER_ID, trip.id());
        schedules.deleteById(trip.id());
        UUID restoredId = archive.restore(USER_ID, copy);

        assertThat(courseStops.of(restoredId))
                .extracting(CourseStop::title, CourseStop::time, CourseStop::location, CourseStop::memo)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("새별오름", LocalTime.of(11, 0), "애월", null),
                        org.assertj.core.groups.Tuple.tuple("편의점", null, null, "물"),
                        org.assertj.core.groups.Tuple.tuple("주유소", null, null, null));
    }

    /** 그 사이 종류를 지웠으면 종류 없이 되살린다. 없는 종류를 가리키는 일정을 만들지 않는다. */
    @Test
    void dropsACategoryThatNoLongerExists() {
        Schedule original = schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "치과",
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        UUID.randomUUID(),
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));

        CancelledSchedule copy = archive.copyOf(USER_ID, original.id());
        UUID restoredId = archive.restore(USER_ID, copy);

        assertThat(schedules
                        .findByIdAndUserId(restoredId, USER_ID)
                        .orElseThrow()
                        .categoryId())
                .isNull();
    }

    /** 없는 일정·남의 일정은 지우기와 같은 실패다. 부르는 쪽이 그 대상 하나만 건너뛴다. */
    @Test
    void cannotCopyAScheduleThatIsNotThere() {
        Schedule someoneElses = schedules.save(Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "남의 일정", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of())));

        assertThatThrownBy(() -> archive.copyOf(USER_ID, someoneElses.id()))
                .isInstanceOf(ScheduleTargetGoneException.class);
        assertThatThrownBy(() -> archive.copyOf(USER_ID, UUID.randomUUID()))
                .isInstanceOf(ScheduleTargetGoneException.class);
    }

    /** 계열을 지웠다 되살리면 회차 예외와 하위 작업 회차 체크도 새 id의 계열에 돌아온다. 줄은 차례로 잇는다. */
    @Test
    void restoresTheOccurrenceOverridesAndStepChecksOfASeries() {
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        UUID second = UUID.randomUUID();
        steps.replace(
                weekly.id(),
                List.of(
                        new ScheduleStep(UUID.randomUUID(), "안건 모으기", 0, null),
                        new ScheduleStep(second, "회의록", 1, null)));
        stepChecks.check(weekly.id(), second, LocalDate.of(2026, 10, 2), NOW);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 10, 9)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        LocalDate.of(2026, 10, 16),
                        OffsetDateTime.parse("2026-10-17T14:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-17T15:00:00+09:00"),
                        false,
                        "분기 회의",
                        null));

        CancelledSchedule copy = archive.copyOf(USER_ID, weekly.id());
        schedules.deleteById(weekly.id());
        overrides.forget(weekly.id());
        UUID restoredId = archive.restore(USER_ID, copy);

        assertThat(overrides.of(restoredId).all())
                .extracting(OccurrenceOverride::date, OccurrenceOverride::cancelled, OccurrenceOverride::title)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 10, 9), true, null),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 10, 16), false, "분기 회의"));
        UUID restoredSecond = steps.of(restoredId).get(1).id();
        assertThat(stepChecks.on(restoredId, LocalDate.of(2026, 10, 2))).containsOnlyKeys(restoredSecond);
    }

    /**
     * "이번 회차만" 지운 것을 되돌리면 그 회차의 예외가 지우기 전 모습으로 돌아온다 — 없었으면 예외가 없어지고, 이름만 바꿔
     * 뒀으면 그 이름으로. 계열은 원래 id 그대로다.
     */
    @Test
    void restoresOneOccurrenceToWhatItWasBeforeTheCancel() {
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        LocalDate plain = LocalDate.of(2026, 10, 2);
        LocalDate renamed = LocalDate.of(2026, 10, 9);
        OccurrenceOverride name = OccurrenceOverride.of(renamed, null, null, null, "분기 회의", null);
        overrides.given(weekly.id(), name);

        CancelledSchedule plainCopy = archive.copyOfOccurrence(USER_ID, weekly.id(), plain);
        CancelledSchedule renamedCopy = archive.copyOfOccurrence(USER_ID, weekly.id(), renamed);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(plain));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(renamed));

        assertThat(archive.restore(USER_ID, plainCopy)).isEqualTo(weekly.id());
        assertThat(archive.restore(USER_ID, renamedCopy)).isEqualTo(weekly.id());

        assertThat(overrides.of(weekly.id()).on(plain)).isEmpty();
        assertThat(overrides.of(weekly.id()).on(renamed)).contains(name);
    }

    /** 모임 일정의 지운 회차를 되돌리면 손으로 원래대로 돌린 것처럼 참여자에게 그 회차를 다시 묻는다. */
    @Test
    void restoringAnOccurrenceOfATeamScheduleAsksItsParticipantsAgain() {
        InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
        InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
        ScheduleCopyArchive teamArchive = new ScheduleCopyArchive(
                schedules,
                steps,
                completions,
                categories,
                Clock.fixed(NOW, ZoneOffset.UTC),
                overrides,
                stepChecks,
                new RestoreOccurrence(overrides),
                userId -> ZoneId.of("Asia/Seoul"),
                courseStops,
                new TeamScheduleChanges(
                        records, members, TeamScheduleChangeNotices.NONE, Clock.fixed(NOW, ZoneOffset.UTC)));
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        UUID participant = UUID.randomUUID();
        records.attach(weekly.id(), USER_ID, UUID.randomUUID(), TeamAudience.ALL, true);
        members.join(weekly.id(), participant, ScheduleRole.EDITOR);
        LocalDate date = LocalDate.of(2026, 10, 2);
        CancelledSchedule copy = teamArchive.copyOfOccurrence(USER_ID, weekly.id(), date);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(date));

        teamArchive.restore(USER_ID, copy);

        assertThat(records.requestsOf(weekly.id(), participant)).singleElement().satisfies(request -> {
            assertThat(request.kind()).isEqualTo(TeamRequestKind.RECONFIRM);
            assertThat(request.status()).isEqualTo(TeamRequestStatus.PENDING);
            assertThat(request.occurrenceDate()).isEqualTo(date);
        });
        assertThat(records.requestsOf(weekly.id(), USER_ID)).isEmpty();
    }

    /** 그사이 계열이 지워졌으면 그 회차는 되살리지 못한다. */
    @Test
    void cannotRestoreAnOccurrenceOfAGoneSeries() {
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        CancelledSchedule copy = archive.copyOfOccurrence(USER_ID, weekly.id(), LocalDate.of(2026, 10, 2));
        schedules.deleteById(weekly.id());

        assertThatThrownBy(() -> archive.restore(USER_ID, copy)).isInstanceOf(ScheduleNotFoundException.class);
    }

    private static NewSchedule weeklyMeeting() {
        return new NewSchedule(
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-25T10:00:00+09:00"),
                OffsetDateTime.parse("2026-09-25T11:00:00+09:00"),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
    }
}
