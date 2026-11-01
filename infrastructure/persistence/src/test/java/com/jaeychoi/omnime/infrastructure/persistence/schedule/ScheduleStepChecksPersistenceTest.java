package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 반복 일정의 하위 작업 회차 체크를 실제 Postgres에 건다 — 목록을 다시 저장해도 남은 줄의 체크가 살고 사라진 줄의 체크만
 * 지워지는지, 반복을 켜고 끌 때 체크가 계열 칸과 회차 체크 사이를 옮겨 가는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleStepChecksPersistenceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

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

    private JpaScheduleRepository schedules;
    private JpaScheduleSteps steps;
    private JpaScheduleStepChecks checks;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        checks = new JpaScheduleStepChecks(stepCheckJpaRepository, scheduleJpaRepository);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                SchedulePersistenceConfiguration.seriesFollowers(
                        new JpaScheduleOccurrenceOverrides(
                                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions),
                        checks));
        steps = new JpaScheduleSteps(
                stepJpaRepository,
                stepCheckJpaRepository,
                transactions,
                new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc));
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "재영-" + userId);
    }

    /** 남은 줄(같은 id)의 체크는 살고, 목록에서 빠진 줄의 체크만 지워진다 — 같은 트랜잭션이다. */
    @Test
    void replacingTheListKeepsChecksOfKeptLinesAndDropsTheRest() {
        Schedule weekly = schedules.save(schedule(ScheduleRecurrence.WEEKLY));
        UUID kept = UUID.randomUUID();
        UUID dropped = UUID.randomUUID();
        steps.replace(
                weekly.id(),
                List.of(new ScheduleStep(kept, "안건 모으기", 0, null), new ScheduleStep(dropped, "회의록", 1, null)));
        checks.check(weekly.id(), kept, MONDAY, Instant.now());
        checks.check(weekly.id(), dropped, MONDAY, Instant.now());

        steps.replace(weekly.id(), List.of(new ScheduleStep(kept, "안건 모으기", 0, null)));

        assertThat(checks.on(weekly.id(), MONDAY)).containsOnlyKeys(kept);
    }

    /** 두 번 눌러도 기본 키가 부딪히지 않고 처음 체크한 때가 남는다. 회차마다 센다. */
    @Test
    void checksOncePerOccurrenceAndCountsPerOccurrence() {
        Schedule weekly = schedules.save(schedule(ScheduleRecurrence.WEEKLY));
        UUID step = UUID.randomUUID();
        steps.replace(weekly.id(), List.of(new ScheduleStep(step, "안건 모으기", 0, null)));
        Instant first = Instant.parse("2026-09-27T01:00:00Z");

        checks.check(weekly.id(), step, MONDAY, first);
        checks.check(weekly.id(), step, MONDAY, first.plusSeconds(3600));

        assertThat(checks.on(weekly.id(), MONDAY).get(step).toInstant()).isEqualTo(first);
        assertThat(checks.counts(Map.of(weekly.id(), Set.of(MONDAY, MONDAY.plusDays(7)))))
                .isEqualTo(Map.of(weekly.id(), Map.of(MONDAY, 1)));
        checks.uncheck(weekly.id(), step, MONDAY);
        assertThat(checks.on(weekly.id(), MONDAY)).isEmpty();
    }

    /** 반복을 켜면 계열 칸의 체크가 첫 회차의 체크로 옮겨 가고 계열 칸은 비워진다. */
    @Test
    void turningRecurrenceOnMovesTheCheckToTheFirstOccurrence() {
        Schedule once = schedules.save(schedule(ScheduleRecurrence.NONE));
        UUID step = UUID.randomUUID();
        OffsetDateTime doneAt = OffsetDateTime.parse("2026-09-20T01:00:00Z");
        steps.replace(once.id(), List.of(new ScheduleStep(step, "안건 모으기", 0, doneAt)));

        schedules.update(once.id(), userId, current -> current.applying(recurrence(ScheduleRecurrence.WEEKLY)));

        assertThat(steps.of(once.id())).noneMatch(ScheduleStep::isDone);
        assertThat(checks.on(once.id(), LocalDate.of(2026, 9, 21))).containsOnlyKeys(step);
    }

    /** 반복을 끄면 새 첫날 회차의 체크가 계열 칸으로 옮겨 가고 회차 체크는 모두 지워진다. */
    @Test
    void turningRecurrenceOffMovesTheFirstDaysCheckBack() {
        Schedule weekly = schedules.save(schedule(ScheduleRecurrence.WEEKLY));
        UUID step = UUID.randomUUID();
        steps.replace(weekly.id(), List.of(new ScheduleStep(step, "안건 모으기", 0, null)));
        checks.check(weekly.id(), step, LocalDate.of(2026, 9, 21), Instant.parse("2026-09-21T01:00:00Z"));
        checks.check(weekly.id(), step, MONDAY, Instant.parse("2026-09-28T01:00:00Z"));

        schedules.update(weekly.id(), userId, current -> current.applying(recurrence(ScheduleRecurrence.NONE)));

        assertThat(steps.of(weekly.id())).allMatch(ScheduleStep::isDone);
        // 체크는 한 곳이다(재설계 PR-E) — 첫날 회차의 체크만 남아 시작 날 체크가 되고, 다른 회차 체크는 지워진다.
        assertThat(jdbc.queryForList(
                        "SELECT occurrence_date FROM schedule_step_checks WHERE schedule_id = ?",
                        LocalDate.class,
                        weekly.id()))
                .containsExactly(LocalDate.of(2026, 9, 21));
    }

    private static ScheduleUpdate recurrence(ScheduleRecurrence recurrence) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, null, false, null, recurrence, null, false);
    }

    private Schedule schedule(ScheduleRecurrence recurrence) {
        return Schedule.create(
                userId,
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
                        recurrence,
                        null));
    }
}
