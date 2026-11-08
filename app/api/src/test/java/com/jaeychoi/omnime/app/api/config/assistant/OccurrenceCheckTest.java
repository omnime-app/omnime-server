package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 반복 일정의 회차는 말한 날과 맞아야 바꾸고 지운다(2026-11-07). 화요일 아침 7–8시 수영(매주), 오늘은 11월 3일(화).
 */
class OccurrenceCheckTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);
    private static final UUID ME = UUID.randomUUID();

    private final Schedule swim = schedule(ScheduleRecurrence.WEEKLY);

    @Test
    void withoutADayATodaysOccurrenceThatHasEndedIsAskedAboutNotSwappedForTheNextOne() {
        Optional<ToolOutput> refused = check(swim, "10:31", Optional.empty(), Optional.empty());

        assertThat(reasonOf(refused))
                .containsEntry("reason", OccurrenceCheck.OCCURRENCE_PASSED)
                .containsEntry("day", "2026-11-03")
                .containsEntry("that_day_starts", "07:00")
                .containsEntry("next_occurrence", "2026-11-10");
    }

    @Test
    void withoutADayATodaysOccurrenceStillAheadGoesThrough() {
        assertThat(check(swim, "06:30", Optional.empty(), Optional.empty())).isEmpty();
    }

    @Test
    void aDayWithNoOccurrenceDoesNotFallThroughToTheNextOne() {
        Optional<ToolOutput> refused = check(swim, "10:31", Optional.of(TODAY.plusDays(1)), Optional.empty());

        assertThat(reasonOf(refused))
                .containsEntry("reason", OccurrenceCheck.OCCURRENCE_NOT_ON_DAY)
                .containsEntry("day", "2026-11-04")
                .containsEntry("next_occurrence", "2026-11-10")
                .doesNotContainKey("that_day_starts");
    }

    /** "놓친 수영을 내일로"는 있을 수 있다 — 막지 않고, 바로 하지 않고 카드로 묻는다. */
    @Test
    void namingTodaysEndedOccurrenceGoesToACard() {
        ToolContext context = context();

        Optional<ToolOutput> result = new OccurrenceCheck(
                        view(swim),
                        new InMemoryScheduleOccurrenceOverrides(new InMemoryScheduleRepository()),
                        clockAt("10:31"))
                .refusal(context, swim.id(), Optional.of(TODAY), false, Optional.of(TODAY.plusDays(1)), SEOUL);

        assertThat(result).isEmpty();
        assertThat(context.guessedTarget()).isTrue();
    }

    @Test
    void movingOntoADayTheSeriesAlreadyHasIsRefused() {
        Optional<ToolOutput> refused = check(swim, "06:30", Optional.of(TODAY), Optional.of(TODAY.plusWeeks(1)));

        assertThat(reasonOf(refused))
                .containsEntry("reason", OccurrenceCheck.SERIES_ALREADY_ON_DAY)
                .containsEntry("day", "2026-11-10");
        assertThat(check(swim, "06:30", Optional.of(TODAY), Optional.of(TODAY.plusDays(1))))
                .isEmpty();
    }

    @Test
    void theWholeSeriesAndAOneOffScheduleAreNotChecked() {
        OccurrenceCheck check = new OccurrenceCheck(
                view(swim),
                new InMemoryScheduleOccurrenceOverrides(new InMemoryScheduleRepository()),
                clockAt("10:31"));
        assertThat(check.refusal(context(), swim.id(), Optional.empty(), true, Optional.empty(), SEOUL))
                .isEmpty();

        Schedule once = schedule(ScheduleRecurrence.NONE);
        assertThat(check(once, "10:31", Optional.empty(), Optional.empty())).isEmpty();
    }

    private static Optional<ToolOutput> check(
            Schedule schedule, String now, Optional<LocalDate> occurrence, Optional<LocalDate> movesTo) {
        return new OccurrenceCheck(
                        view(schedule),
                        new InMemoryScheduleOccurrenceOverrides(new InMemoryScheduleRepository()),
                        clockAt(now))
                .refusal(context(), schedule.id(), occurrence, false, movesTo, SEOUL);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> reasonOf(Optional<ToolOutput> refused) {
        assertThat(refused).isPresent();
        return (Map<String, Object>) refused.get().notes().get("not_proposed");
    }

    private static Schedule schedule(ScheduleRecurrence recurrence) {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-27T07:00:00+09:00");
        return Schedule.create(
                ME,
                new NewSchedule(
                        "수영",
                        null,
                        start,
                        start.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null));
    }

    private static ViewSchedule view(Schedule schedule) {
        return new ViewSchedule(null, null, null, null, null) {
            @Override
            public ViewedSchedule view(UUID userId, UUID scheduleId) {
                return new ViewedSchedule(
                        schedule,
                        new ScheduleAccess(scheduleId, ME, ScheduleRole.OWNER),
                        0,
                        null,
                        null,
                        null,
                        null,
                        null);
            }
        };
    }

    private static ToolContext context() {
        return ToolContext.root(AgentPrincipal.of(ME, AgentChannel.APP), UUID.randomUUID(), "schedule");
    }

    private static Clock clockAt(String time) {
        return Clock.fixed(
                OffsetDateTime.parse("2026-11-03T" + time + ":00+09:00").toInstant(), SEOUL);
    }
}
