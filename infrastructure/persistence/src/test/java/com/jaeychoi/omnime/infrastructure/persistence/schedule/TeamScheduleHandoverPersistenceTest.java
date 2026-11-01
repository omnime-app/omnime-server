package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 모임 일정 정리의 SQL을 실제 Postgres에서 본다 — 주인 넘기기가 멤버 줄·알림·회차 예외·외부 캘린더 짝·체크 기간을 함께 옮기는지, 떠나는
 * 사람이 걸린 일정 찾기, 모임 단위 숨김·되살리기·완전 삭제, 회차별 빠짐 지우기.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamScheduleHandoverPersistenceTest {

    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-10-05T10:00:00+09:00");
    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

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
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcTeamScheduleRecords records;
    private JdbcTeamScheduleOwners owners;
    private UUID owner;
    private UUID member;
    private UUID stranger;
    private UUID team;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        records = new JdbcTeamScheduleRecords(named, transactions);
        owners = new JdbcTeamScheduleOwners(named);
        owner = user("주인");
        member = user("민수");
        stranger = user("남");
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "id = ?", team);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", owner, member, stranger);
    }

    @Test
    void handingOverMovesTheScheduleWithTheNewOwnersReminders() {
        Schedule meeting = teamSchedule(owner, "회의", List.of(60));
        joinWithReminders(meeting.id(), member, 15, 5);
        jdbc.update(
                "INSERT INTO schedule_member_periods (schedule_id, user_id, started_at) VALUES (?, ?, now())",
                meeting.id(),
                member);
        jdbc.update(
                "INSERT INTO schedule_occurrence_overrides (schedule_id, occurrence_date, cancelled)"
                        + " VALUES (?, DATE '2026-10-06', TRUE)",
                meeting.id());
        UUID deviceConnection = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)"
                        + " VALUES (?, ?, 'apple_local', 'DEVICE', 'TWO_WAY', now())",
                deviceConnection,
                owner);
        jdbc.update(
                "INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,"
                        + " last_synced_at) VALUES (gen_random_uuid(), ?, ?, 'e-1', 'EXPORTED', 'LINKED', now())",
                deviceConnection,
                meeting.id());

        assertThat(records.teamOf(meeting.id()).orElseThrow().handedOver()).isFalse();

        owners.handOver(meeting.id(), owner, member, NOW);

        Schedule moved = schedules.findByIdAndUserId(meeting.id(), member).orElseThrow();
        assertThat(moved.reminderMinutesBeforeList()).containsExactlyInAnyOrder(5, 15);
        assertThat(moved.externalCalendar().isPresent()).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_members WHERE schedule_id = ?", Integer.class, meeting.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_member_reminders WHERE schedule_id = ?",
                        Integer.class,
                        meeting.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_occurrence_overrides WHERE schedule_id = ?",
                        Integer.class,
                        meeting.id()))
                .as("회차 예외는 일정을 따라간다 — 주인 칸이 없다(재설계 PR-E)")
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_member_periods WHERE schedule_id = ? AND ended_at IS NULL",
                        Integer.class,
                        meeting.id()))
                .isZero();
        assertThat(records.teamOf(meeting.id()).map(ScheduleTeam::ownerId)).contains(member);
        assertThat(records.teamOf(meeting.id()).map(ScheduleTeam::handedOverAt)).contains(NOW);
        assertThatThrownBy(() -> owners.handOver(meeting.id(), owner, member, NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void handingOverAgainMovesTheHandedOverTime() {
        Schedule meeting = teamSchedule(owner, "회의", List.of());
        joinWithReminders(meeting.id(), member);
        owners.handOver(meeting.id(), owner, member, NOW);
        joinWithReminders(meeting.id(), owner);
        Instant later = NOW.plusSeconds(3600);

        owners.handOver(meeting.id(), member, owner, later);

        assertThat(records.teamOf(meeting.id()).map(ScheduleTeam::handedOverAt)).contains(later);
    }

    @Test
    void onlyATeamScheduleCanBeHandedOver() {
        Schedule personal = schedules.save(Schedule.create(owner, single("개인 일정")));

        // 넘김은 모임 곁 줄이 있는 일정만 — 전에는 일정 칸 CHECK(ck_schedules_team_handed_over)가, 이제는 넘기는 문장이 막는다(재설계 PR-D).
        assertThatThrownBy(() -> owners.handOver(personal.id(), owner, member, NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not a team schedule");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_edit_history WHERE schedule_id = ?", Long.class, personal.id()))
                .isZero();
    }

    @Test
    void findsEveryTeamScheduleSomeoneIsTiedTo() {
        Schedule owned = teamSchedule(owner, "내가 만든 것", List.of());
        Schedule joined = teamSchedule(member, "함께하는 것", List.of());
        joinWithReminders(joined.id(), owner);
        Schedule asked = teamSchedule(member, "요청 받은 것", List.of());
        jdbc.update(
                "INSERT INTO team_schedule_requests (id, schedule_id, user_id, kind, status, created_at)"
                        + " VALUES (?, ?, ?, 'INVITE', 'PENDING', now())",
                UUID.randomUUID(),
                asked.id(),
                owner);
        Schedule skipped = teamSchedule(member, "빠진 것", List.of());
        records.skip(skipped.id(), owner, LocalDate.parse("2026-10-05"));
        teamSchedule(member, "상관없는 것", List.of());
        Schedule personal = schedules.save(Schedule.create(owner, single("개인 일정")));

        assertThat(records.involving(team, owner))
                .extracting(ScheduleTeam::scheduleId)
                .containsExactlyInAnyOrder(owned.id(), joined.id(), asked.id(), skipped.id())
                .doesNotContain(personal.id());

        records.clearSkips(skipped.id(), owner);

        assertThat(records.skipsOf(skipped.id(), owner)).isEmpty();
    }

    /** 숨김은 모임 상태를 조인해 읽는다(재설계 PR-D) — 삭제 대기·운영자 숨김이면 그 모임 일정이 모두 숨고, 풀리면 그대로 돌아온다. */
    @Test
    void hidesWithTheTeamStateAndPurgesTheWholeTeam() {
        Schedule first = teamSchedule(owner, "첫째", List.of());
        Schedule second = teamSchedule(member, "둘째", List.of());
        Schedule personal = schedules.save(Schedule.create(owner, single("개인 일정")));

        jdbc.update(
                "UPDATE teams SET status = 'PENDING_DELETE', delete_requested_at = ? WHERE id = ?",
                java.sql.Timestamp.from(NOW),
                team);

        assertThat(records.ofTeam(team))
                .extracting(ScheduleTeam::scheduleId, ScheduleTeam::hiddenAt)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(first.id(), NOW),
                        org.assertj.core.groups.Tuple.tuple(second.id(), NOW));

        jdbc.update("UPDATE teams SET status = 'ACTIVE', delete_requested_at = NULL WHERE id = ?", team);

        assertThat(records.ofTeam(team)).noneMatch(ScheduleTeam::isHidden);

        jdbc.update("UPDATE teams SET moderated_hidden_at = ? WHERE id = ?", java.sql.Timestamp.from(NOW), team);

        assertThat(records.ofTeam(team)).allMatch(ScheduleTeam::isHidden);

        jdbc.update("UPDATE teams SET moderated_hidden_at = NULL WHERE id = ?", team);

        assertThat(records.deleteTeam(team)).isEqualTo(2);
        assertThat(records.ofTeam(team)).isEmpty();
        assertThat(schedules.findByIdAndUserId(personal.id(), owner)).isPresent();
    }

    /** 넘긴 사람이 남긴 연장·근무 종료 알림 상태는 새 주인에게 옮기지 않고 지운다(#533 설계 메모 3-c). */
    @Test
    void handingOverDropsTheOvertimeAndAskStateLeftByTheFormerOwner() {
        Schedule meeting = teamSchedule(owner, "회의", List.of());
        jdbc.update("INSERT INTO shift_overtimes (schedule_id, minutes, side) VALUES (?, 100, 'AFTER')", meeting.id());
        jdbc.update(
                "INSERT INTO shift_overtime_asks (schedule_id, answer, answered_at) VALUES (?, 'NONE', now())",
                meeting.id());
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                meeting.id(),
                member);

        owners.handOver(meeting.id(), owner, member, NOW);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?", Integer.class, meeting.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtime_asks WHERE schedule_id = ?", Integer.class, meeting.id()))
                .isZero();
    }

    private Schedule teamSchedule(UUID by, String title, List<Integer> reminders) {
        Schedule saved = schedules.save(Schedule.create(
                by,
                new NewSchedule(title, null, MONDAY, MONDAY.plusHours(1), false, "Asia/Seoul", null, null, reminders)));
        TeamScheduleRows.attach(jdbc, saved.id(), team, "SELECTED", true);
        return saved;
    }

    private void joinWithReminders(UUID scheduleId, UUID userId, int... minutes) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                scheduleId,
                userId);
        for (int minute : minutes) {
            jdbc.update(
                    "INSERT INTO schedule_member_reminders (schedule_id, user_id, minutes_before) VALUES (?, ?, ?)",
                    scheduleId,
                    userId,
                    minute);
        }
    }

    private static NewSchedule single(String title) {
        return new NewSchedule(title, null, MONDAY, MONDAY.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
