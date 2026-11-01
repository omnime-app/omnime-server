package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * "이 일정부터 앞으로 전부"가 한 트랜잭션으로 쓰이는지 실제 Postgres에서 본다 — 예외·완료 기록이 날짜로 나뉘어 옮겨 가고,
 * 하위 작업 목록이 새 계열에 생기고, 중간에 실패하면 아무것도 바뀌지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleSeriesSplitPersistenceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate OCT_5 = LocalDate.of(2026, 10, 5);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private ScheduleOccurrenceOverrideJpaRepository overrideJpaRepository;

    @Autowired
    private ScheduleStepJpaRepository stepJpaRepository;

    @Autowired
    private ScheduleStepCheckJpaRepository stepCheckJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleOccurrenceOverrides overrides;
    private JpaScheduleRepository schedules;
    private JdbcTogetherLedger checks;
    private JpaScheduleSteps steps;
    private JpaScheduleStepChecks stepChecks;
    private JpaScheduleSeriesSplits splits;
    private SplitScheduleSeries split;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        overrides = new JpaScheduleOccurrenceOverrides(
                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions);
        stepChecks = new JpaScheduleStepChecks(stepCheckJpaRepository, scheduleJpaRepository);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                SchedulePersistenceConfiguration.seriesFollowers(overrides, stepChecks));
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        checks = new JdbcTogetherLedger(named);
        steps = new JpaScheduleSteps(stepJpaRepository, stepCheckJpaRepository, transactions, named);
        splits = new JpaScheduleSeriesSplits(
                schedules,
                overrideJpaRepository,
                named,
                stepJpaRepository,
                stepCheckJpaRepository,
                overrides,
                transactions);
        split = new SplitScheduleSeries(
                schedules, overrides, splits, (user, category) -> {}, (user, category) -> false);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "재영-" + userId);
    }

    @Test
    void movesTheLaterHalfToTheNewSeriesInOneGo() {
        Schedule weekly = schedules.save(weeklyMeeting());
        cancel(weekly, LocalDate.of(2026, 9, 28));
        cancel(weekly, LocalDate.of(2026, 10, 12));
        checks.checkAsOwner(weekly.id(), LocalDate.of(2026, 9, 21), Instant.now());
        checks.checkAsOwner(weekly.id(), OCT_5, Instant.now());
        UUID stepId = UUID.randomUUID();
        steps.replace(weekly.id(), List.of(new ScheduleStep(stepId, "안건 모으기", 0, null)));
        stepChecks.check(weekly.id(), stepId, LocalDate.of(2026, 9, 28), Instant.now());
        stepChecks.check(weekly.id(), stepId, OCT_5, Instant.now());

        ScheduleSeriesSplits.Split result = split.split(
                userId,
                weekly.id(),
                OCT_5,
                new ScheduleUpdate("주간 회의 (새 팀)", null, null, null, null, null, null, null, null),
                SEOUL);

        UUID nextId = result.next().id();
        assertThat(schedules
                        .findByIdAndUserId(weekly.id(), userId)
                        .orElseThrow()
                        .recurrenceEndAt())
                .isEqualTo(OffsetDateTime.parse("2026-10-04T23:59:59+09:00"));
        assertThat(schedules.findByIdAndUserId(nextId, userId).orElseThrow().title())
                .isEqualTo("주간 회의 (새 팀)");
        assertThat(overrides.of(weekly.id()).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 9, 28));
        assertThat(overrides.of(nextId).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 10, 12));
        assertThat(checks.checksSince(List.of(weekly.id()), LocalDate.of(2026, 1, 1))
                        .get(weekly.id())
                        .keySet())
                .containsExactly(LocalDate.of(2026, 9, 21));
        assertThat(checks.checksSince(List.of(nextId), LocalDate.of(2026, 1, 1))
                        .get(nextId)
                        .keySet())
                .containsExactly(OCT_5);
        assertThat(steps.of(nextId)).extracting(ScheduleStep::title).containsExactly("안건 모으기");
        assertThat(steps.of(weekly.id())).extracting(ScheduleStep::title).containsExactly("안건 모으기");
        UUID nextStepId = steps.of(nextId).getFirst().id();
        assertThat(stepChecks.on(weekly.id(), LocalDate.of(2026, 9, 28))).containsOnlyKeys(stepId);
        assertThat(stepChecks.on(weekly.id(), OCT_5)).isEmpty();
        assertThat(stepChecks.on(nextId, OCT_5)).as("그날의 체크는 새 계열의 짝 줄로").containsOnlyKeys(nextStepId);
    }

    /** 계획을 세운 뒤 옛 계열의 규칙이 바뀌었으면 진다 — 새 계열도, 옮긴 예외도 남지 않는다. */
    @Test
    void leavesNothingBehindWhenItLosesARace() {
        Schedule weekly = schedules.save(weeklyMeeting());
        cancel(weekly, LocalDate.of(2026, 10, 12));
        Schedule stale = weekly;
        schedules.update(
                weekly.id(),
                userId,
                current -> current.applying(new ScheduleUpdate(
                        null,
                        null,
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T12:00:00+09:00"),
                        null,
                        null,
                        null,
                        null,
                        null)));
        Schedule next = new Schedule(
                UUID.randomUUID(),
                userId,
                "새 계열",
                null,
                OffsetDateTime.parse("2026-10-05T10:00:00+09:00"),
                OffsetDateTime.parse("2026-10-05T11:00:00+09:00"),
                false,
                SEOUL,
                null,
                null,
                null,
                stale.source(),
                stale.readOnly(),
                null,
                stale.origin(),
                stale.externalCalendar(),
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null,
                List.of(),
                null,
                List.of());

        assertThatThrownBy(() -> splits.apply(new ScheduleSeriesSplits.SeriesSplit(stale, stale, next, OCT_5)))
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(schedules.findByIdAndUserId(next.id(), userId)).isEmpty();
        assertThat(overrides.of(weekly.id()).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 10, 12));
    }

    private void cancel(Schedule series, LocalDate date) {
        overrides.write(
                series.id(), userId, date, (schedule, current) -> Optional.of(OccurrenceOverride.cancelled(date)));
    }

    private Schedule weeklyMeeting() {
        return Schedule.create(
                userId,
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        "회의실 A",
                        null,
                        null,
                        List.of(10),
                        ScheduleRecurrence.WEEKLY,
                        null));
    }
}
