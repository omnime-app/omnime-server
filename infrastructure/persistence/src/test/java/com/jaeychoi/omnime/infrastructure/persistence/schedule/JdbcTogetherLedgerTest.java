package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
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
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 함께하는 사람 저장소를 실제 Postgres에 건다 — 자리 판정, 각자의 알림, 계열을 나눌 때 옮기기, 그리고 마지막 수정을 적어도
 * 일정 행의 {@code version}이 오르지 않는지(편집 중인 사람이 충돌하지 않게).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcTogetherLedgerTest {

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
    private JdbcScheduleMembers members;
    private UUID owner;
    private UUID editor;
    private UUID viewer;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        JpaScheduleStepChecks checks =
                new JpaScheduleStepChecks(stepCheckJpaRepository, stepJpaRepository, scheduleJpaRepository);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                Runnable::run,
                (user, id) -> {},
                SchedulePersistenceConfiguration.seriesFollowers(
                        new JpaScheduleOccurrenceOverrides(
                                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions),
                        checks));
        members = new JdbcScheduleMembers(new NamedParameterJdbcTemplate(jdbc), transactions);
        owner = user("소유자");
        editor = user("민수");
        viewer = user("수진");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", owner, editor, viewer);
    }

    /** 체크는 체크한 순으로 읽고, 같은 사람이 두 번 눌러도 하나다. 풀면 빠진다. */
    @Test
    void keepsEachPersonsCheckInTheOrderTheyChecked() {
        JdbcTogetherLedger ledger = new JdbcTogetherLedger(new NamedParameterJdbcTemplate(jdbc));
        Schedule meeting = meeting();
        LocalDate day = LocalDate.of(2026, 9, 28);

        ledger.check(meeting.id(), day, editor, Instant.parse("2026-09-28T01:00:00Z"));
        ledger.check(meeting.id(), day, owner, Instant.parse("2026-09-28T02:00:00Z"));
        ledger.check(meeting.id(), day, editor, Instant.parse("2026-09-28T03:00:00Z"));

        assertThat(ledger.checksIn(List.of(meeting.id()), day, day)
                        .get(meeting.id())
                        .get(day))
                .containsExactly(editor, owner);

        ledger.uncheck(meeting.id(), day, editor);
        assertThat(ledger.checksIn(List.of(meeting.id()), day, day)
                        .get(meeting.id())
                        .get(day))
                .containsExactly(owner);
    }

    /**
     * 체크할 수 있던 기간은 멤버 행을 바꾸는 곳이 함께 적는다 — 체크할 수 있는 자리로 들어오면 열고, 나가면 닫는다. 보기만
     * 가능은 열지 않는다. 닫힌 기간은 멤버 행이 지워져도 남는다.
     */
    @Test
    void opensAndClosesThePeriodAlongWithTheMemberRow() {
        JdbcTogetherLedger ledger = new JdbcTogetherLedger(new NamedParameterJdbcTemplate(jdbc));
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        Schedule meeting = meeting();
        join(meeting.id(), editor, "EDITOR");
        CheckPeriodsSql.openIfChecking(named, meeting.id(), editor, ScheduleRole.EDITOR);
        join(meeting.id(), viewer, "VIEWER");
        CheckPeriodsSql.openIfChecking(named, meeting.id(), viewer, ScheduleRole.VIEWER);

        assertThat(ledger.ownersOfSchedulesWithOpenPeriods()).containsEntry(meeting.id(), owner);
        assertThat(ledger.periodsOf(List.of(meeting.id())).get(meeting.id()))
                .singleElement()
                .satisfies(period -> {
                    assertThat(period.userId()).isEqualTo(editor);
                    assertThat(period.to()).isNull();
                });

        members.remove(meeting.id(), editor);

        assertThat(ledger.periodsOf(List.of(meeting.id())).get(meeting.id()))
                .singleElement()
                .satisfies(period -> assertThat(period.to()).isNotNull());
        assertThat(ledger.ownersOfSchedulesWithOpenPeriods()).doesNotContainKey(meeting.id());
    }

    private Schedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        "주간 회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of())));
    }

    private void join(UUID scheduleId, UUID userId, String role) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, ?, NOW())",
                scheduleId,
                userId,
                role);
    }

    private long version(UUID scheduleId) {
        return jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, scheduleId);
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
