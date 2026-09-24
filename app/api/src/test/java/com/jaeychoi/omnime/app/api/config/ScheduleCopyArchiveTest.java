package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleSteps;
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

    private final ScheduleCopyArchive archive =
            new ScheduleCopyArchive(schedules, steps, completions, categories, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void restoresEverythingTheScheduleHadUnderANewId() {
        ScheduleCategory study =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "스터디", "#6366F2", CategoryType.TASK, 0));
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
}
