package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.behavior.BehaviorStep;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.report.ModerationStats;
import com.jaeychoi.omnime.domain.admin.team.TeamStats;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/** 분석 › 모임의 서버 표 집계와 "둘 중 하나라도" 단계 — 실제 스키마에서 센다. */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class TeamMetricsQueryTest {

    private static final Instant FROM = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-08T00:00:00Z");
    private static final Instant DAY = Instant.parse("2026-10-03T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminRows rows;
    private JdbcTeamMetrics metrics;
    private final MetricWindow window = new MetricWindow(FROM, TO);

    @BeforeEach
    void setUp() {
        rows = new AdminRows(jdbc);
        rows.clear();
        jdbc.update("DELETE FROM user_blocks");
        jdbc.update("DELETE FROM reports");
        TeamCleanup.delete(jdbc, "TRUE");
        metrics = new JdbcTeamMetrics(jdbc);
    }

    @Test
    @DisplayName("참여 단계는 바로 들어오기와 가입 신청 중 하나라도 보낸 사람을 센다")
    void anyOfStepCountsEitherEvent() {
        UUID direct = rows.user(FROM);
        UUID applicant = rows.user(FROM);
        rows.event(direct, "team_join_tapped", DAY, "{}");
        rows.event(direct, "team_joined", DAY, "{\"policy\":\"auto\"}");
        rows.event(applicant, "team_join_tapped", DAY, "{}");
        rows.event(applicant, "team_join_requested", DAY, "{\"policy\":\"approval\"}");

        List<FunnelStep> steps = new JdbcBehaviorEventRepository(jdbc)
                .countCumulative(
                        List.of(
                                BehaviorStep.of("tapped", "team_join_tapped"),
                                BehaviorStep.anyOf("joined_or_requested", "team_joined", "team_join_requested")),
                        window,
                        EventFilter.none());

        assertThat(steps)
                .extracting(FunnelStep::name, FunnelStep::users)
                .containsExactly(tuple("tapped", 2L), tuple("joined_or_requested", 2L));
    }

    @Test
    @DisplayName("첫 멤버·가입 승인·모임 현황·한도에 닿은 사람을 모임 표에서 센다")
    void countsTeamsFromServerTables() {
        UUID owner = rows.user(FROM);
        UUID member = rows.user(FROM);
        UUID lonely = rows.user(FROM);
        UUID team = team(owner, DAY);
        member(team, member, "MEMBER", DAY.plusSeconds(60));
        UUID empty = team(lonely, DAY);
        team(member, DAY);
        team(member, DAY);
        jdbc.update(
                """
                INSERT INTO team_join_requests (id, team_id, user_id, invite_generation, status, created_at, decided_at)
                VALUES (?, ?, ?, 1, 'ACCEPTED', ?, ?)
                """,
                UUID.randomUUID(),
                empty,
                member,
                at(DAY),
                at(DAY.plusSeconds(10)));

        assertThat(metrics.ownersWithFirstMember(window, false)).isEqualTo(1);
        assertThat(metrics.approvedApplicants(window, false)).isEqualTo(1);
        TeamStats stats = metrics.count(TO, 3, false);
        assertThat(stats.activeTeams()).isEqualTo(4);
        assertThat(stats.memberCountDistribution())
                .extracting(TeamStats.Bucket::label, TeamStats.Bucket::teams)
                .startsWith(tuple("1", 3L), tuple("2", 1L));
        assertThat(stats.usersAtTeamLimit()).as("멤버는 모임 셋(남의 모임 하나 + 자기 모임 둘)").isEqualTo(1);
    }

    @Test
    @DisplayName("신고는 대상·사유·처리 시간으로, 차단은 기간과 지금으로 센다")
    void countsReportsAndBlocks() {
        UUID reporter = rows.user(FROM);
        UUID subject = rows.user(FROM);
        report(reporter, subject, "USER", "SPAM", DAY, DAY.plusSeconds(1800));
        report(reporter, subject, "USER", "HARASSMENT", DAY, DAY.plusSeconds(3 * 86400 + 60));
        report(reporter, subject, "TEAM", "SPAM", DAY, null);
        jdbc.update(
                "INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
                reporter,
                subject,
                at(DAY));

        ModerationStats stats = metrics.count(window, TO);

        assertThat(stats.reportsByTarget()).containsExactly(new LabelCount("USER", 2), new LabelCount("TEAM", 1));
        assertThat(stats.resolvedInWindow()).isEqualTo(2);
        assertThat(stats.timeToResolve()).contains(new LabelCount("under_1h", 1), new LabelCount("over_3d", 1));
        assertThat(stats.resolvedWithin24h()).isEqualTo(0.5);
        assertThat(stats.pendingNow()).isEqualTo(1);
        assertThat(stats.pendingOver24h()).isEqualTo(1);
        assertThat(stats.blocksInWindow()).isEqualTo(1);
        assertThat(stats.activeBlocks()).isEqualTo(1);
    }

    private UUID team(UUID owner, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', ?, ?)",
                id,
                new byte[] {1},
                at(createdAt),
                at(createdAt));
        member(id, owner, "OWNER", createdAt);
        return id;
    }

    private void member(UUID team, UUID user, String role, Instant joinedAt) {
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, ?, ?)",
                team,
                user,
                role,
                at(joinedAt));
    }

    private void report(UUID reporter, UUID subject, String type, String reason, Instant at, Instant resolvedAt) {
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, reason, status,
                                     resolution, resolved_by, resolved_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                reporter,
                type,
                subject,
                subject,
                reason,
                resolvedAt == null ? "PENDING" : "ACTIONED",
                resolvedAt == null ? null : "SUSPEND_USER",
                resolvedAt == null ? null : UUID.randomUUID(),
                resolvedAt == null ? null : at(resolvedAt),
                at(at));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
