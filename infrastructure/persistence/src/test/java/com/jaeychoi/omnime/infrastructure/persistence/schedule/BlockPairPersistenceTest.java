package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 차단과 일정 질의 — 모임 일정 칸은 차단 관계인 사람이 만든 일정을 참석자가 아니면 빼고(제3자 일정은 그대로), 차단하는 두 사람 사이의 함께하는
 * 일정·기다리는 요청·진행 중 조율을 찾고 닫는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class BlockPairPersistenceTest {

    private static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-10-09T10:00:00+09:00");
    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-10-08T00:00:00+09:00");
    private static final Instant NOW = Instant.parse("2026-10-08T03:00:00Z");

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
    private JdbcTeamScheduleQueries queries;
    private JdbcBlockPairQueries pair;
    private UUID me;
    private UUID them;
    private UUID other;
    private UUID team;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        records = new JdbcTeamScheduleRecords(named, transactions);
        queries = new JdbcTeamScheduleQueries(named);
        pair = new JdbcBlockPairQueries(named);
        me = user("나");
        them = user("상대");
        other = user("제3자");
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "id = ?", team);
        jdbc.update("DELETE FROM schedules WHERE user_id IN (?, ?, ?)", me, them, other);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", me, them, other);
    }

    /** S1′ — 상대가 만든 일정은 내가 참석자가 아니면 칸에서 빠진다. 남긴 일정과 제3자 일정은 그대로다. 차단을 풀면 돌아온다(U1). */
    @Test
    void hidesTheirSchedulesUnlessIAmAParticipant() {
        Schedule theirsOpen = teamSchedule(them);
        Schedule theirsKept = teamSchedule(them);
        Schedule thirdParty = teamSchedule(other);
        join(theirsKept, me);
        block(me, them);

        assertThat(visibleTo(me)).containsExactlyInAnyOrder(theirsKept.id(), thirdParty.id());
        assertThat(visibleTo(them)).contains(theirsOpen.id(), theirsKept.id(), thirdParty.id());

        jdbc.update("DELETE FROM user_blocks");

        assertThat(visibleTo(me)).contains(theirsOpen.id());
    }

    /** 효과는 양쪽에 같이 걸린다(P1) — 나를 차단한 사람의 일정도 빠진다. */
    @Test
    void appliesTheSameWayWhenIAmTheOneBlocked() {
        Schedule theirs = teamSchedule(them);
        block(them, me);

        assertThat(visibleTo(me)).doesNotContain(theirs.id());
    }

    @Test
    void findsSchedulesWeShareAndClosesPendingRequestsBetweenUs() {
        Schedule mine = teamSchedule(me);
        Schedule theirs = teamSchedule(them);
        Schedule thirdParty = teamSchedule(other);
        join(mine, them);
        records.save(TeamScheduleRequest.pending(theirs.id(), me, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(thirdParty.id(), me, TeamRequestKind.INVITE, null, NOW));

        assertThat(pair.sharedSchedules(me, them)).containsExactly(mine.id());
        assertThat(pair.sharedSchedules(them, me)).isEmpty();
        assertThat(pair.closePendingRequestsBetween(me, them, NOW)).isEqualTo(1);
        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_schedule_requests WHERE schedule_id = ? AND user_id = ?",
                        String.class,
                        theirs.id(),
                        me))
                .containsExactly("CANCELED");
        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_schedule_requests WHERE schedule_id = ? AND user_id = ?",
                        String.class,
                        thirdParty.id(),
                        me))
                .containsExactly("PENDING");
    }

    @Test
    void findsLivePollsTheOtherCreatedThatAskMe() {
        UUID live = poll(them, "OPEN");
        poll(them, "CANCELED");
        UUID mine = poll(me, "OPEN");
        jdbc.update(
                "INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer) VALUES (?, ?, 'ASKED', 'PENDING')",
                live,
                me);
        jdbc.update(
                "INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer) VALUES (?, ?, 'ASKED', 'PENDING')",
                mine,
                them);

        assertThat(pair.livePollsAsking(them, me)).containsExactly(live);
        assertThat(pair.livePollsAsking(me, them)).containsExactly(mine);
    }

    private List<UUID> visibleTo(UUID viewer) {
        return queries.visibleIn(team, viewer, false, TeamScheduleScope.UPCOMING, ANCHOR, null, 50);
    }

    private Schedule teamSchedule(UUID owner) {
        Schedule saved = schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        "회의", null, TOMORROW, TOMORROW.plusHours(1), false, "Asia/Seoul", null, null, List.of())));
        records.attach(new ScheduleTeam(
                saved.id(), owner, team, TeamAudience.ALL, true, null, TeamCategoryType.PLAIN, null, true));
        return saved;
    }

    private UUID poll(UUID creator, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO team_time_polls
                    (id, team_id, created_by, title_enc, category_type, audience, apply_open, unit, date_mode,
                     range_start, range_end, duration_days, timezone, deadline_at, status, closed_at,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, 'PLAIN', 'ALL', TRUE, 'DAY', 'RANGE', DATE '2026-10-10', DATE '2026-10-12', 1,
                        'Asia/Seoul', now() + interval '1 day', ?, CASE WHEN ? = 'OPEN' THEN NULL ELSE now() END,
                        now(), now())
                """,
                id,
                team,
                creator,
                new byte[] {1},
                status,
                status);
        return id;
    }

    private void join(Schedule schedule, UUID userId) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', ?)",
                schedule.id(),
                userId,
                NOW.atOffset(ZoneOffset.UTC));
    }

    private void block(UUID blocker, UUID blocked) {
        jdbc.update(
                "INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, now())", blocker, blocked);
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
