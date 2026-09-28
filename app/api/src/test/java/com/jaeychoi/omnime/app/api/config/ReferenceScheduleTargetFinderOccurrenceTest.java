package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 대상을 찾을 때 반복 후보가 <b>가리킨 회차</b>를 정해 제안에 고정한다 — 말한 기간 안의 첫 회차, 기간이 없으면 지금 이후 다음
 * 회차. 회차 예외를 따른다(지운 회차는 건너뛰고 옮긴 회차는 새 시각). 수락이 몇 시에 오든 같은 회차를 가리킨다.
 */
class ReferenceScheduleTargetFinderOccurrenceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 2026-09-27 일요일 서울 정오. */
    private static final Instant NOW = Instant.parse("2026-09-27T03:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ReferenceScheduleTargetFinder finder = new ReferenceScheduleTargetFinder(
            schedules,
            new InMemoryScheduleCategoryRepository(),
            new InMemoryScheduleCompletions(),
            userId -> SEOUL,
            Clock.fixed(NOW, ZoneOffset.UTC),
            null,
            null,
            null,
            0,
            overrides,
            new ResolveScheduleAccess(new InMemoryScheduleMembers(schedules)),
            SharedTargetSchedules.NONE);

    /** 기간을 말했으면 그 안의 회차를 고정한다. 스냅숏에 원래 날짜와 그 회차의 시각이 실린다. */
    @Test
    void pinsTheOccurrenceInsideTheNamedPeriod() {
        Schedule weekly = schedules.save(weeklyMeeting());

        ScheduleTargetCandidate found = only(finder.findCandidates(
                USER_ID,
                new ScheduleReference(
                        ReferenceScope.ONE,
                        null,
                        OffsetDateTime.parse("2026-10-05T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-06T00:00:00+09:00"),
                        null,
                        null),
                20));

        assertThat(found.scheduleId()).isEqualTo(weekly.id());
        TargetSnapshot snapshot = found.snapshot();
        assertThat(snapshot.occurrenceDate()).isEqualTo(LocalDate.of(2026, 10, 5));
        assertThat(snapshot.occurrenceStartAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-10-05T10:00:00+09:00").toInstant());
        assertThat(snapshot.startAt()).as("계열의 시각도 그대로 남는다").isEqualTo(weekly.startAt());
    }

    /** 기간을 말하지 않았으면 지금 이후 다음 회차다 — 지운 회차는 건너뛰고, 옮긴 회차는 옮긴 시각으로 가리킨다. */
    @Test
    void pinsTheNextLiveOccurrenceWhenNoPeriodWasNamed() {
        Schedule weekly = schedules.save(weeklyMeeting());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        LocalDate.of(2026, 10, 5),
                        OffsetDateTime.parse("2026-10-06T15:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-06T16:00:00+09:00"),
                        false,
                        null,
                        null));

        ScheduleTargetCandidate found = only(finder.findCandidatesByIds(
                USER_ID,
                new ScheduleReference(ReferenceScope.ONE, "회의", null, null, null, null),
                List.of(weekly.id())));

        assertThat(found.occurrence().date()).isEqualTo(LocalDate.of(2026, 10, 5));
        assertThat(found.occurrence().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-10-06T15:00:00+09:00").toInstant());
    }

    /** 반복이 아닌 후보는 회차를 고정하지 않는다. */
    @Test
    void leavesAOneOffUnpinned() {
        Schedule once = schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse("2026-09-29T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of())));

        ScheduleTargetCandidate found = only(finder.findCandidatesByIds(
                USER_ID, new ScheduleReference(ReferenceScope.ONE, "치과", null, null, null, null), List.of(once.id())));

        assertThat(found.occurrence()).isNull();
        assertThat(found.snapshot().pinnedOccurrence()).isEmpty();
    }

    private static ScheduleTargetCandidate only(List<ScheduleTargetCandidate> found) {
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    private static Schedule weeklyMeeting() {
        return Schedule.create(
                USER_ID,
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null));
    }
}
