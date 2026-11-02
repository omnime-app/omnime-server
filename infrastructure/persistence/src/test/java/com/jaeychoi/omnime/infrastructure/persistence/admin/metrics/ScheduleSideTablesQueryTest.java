package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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

import com.jaeychoi.omnime.domain.admin.feature.FeatureItem;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.registration.DeletedSchedules;
import com.jaeychoi.omnime.domain.admin.registration.DeletedVia;
import com.jaeychoi.omnime.domain.admin.registration.DeletionAge;
import com.jaeychoi.omnime.domain.admin.registration.GetDeletedSchedules;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 재설계(2026-11-01) 뒤 곁 표를 읽는 관리자 지표를 실제 Postgres에서 본다 — 지운 일정 지표(출처 {@code schedule_origins}·지움 표시)와
 * 챌린지 체크({@code schedule_checks}·모임 성격 {@code team_schedules}).
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleSideTablesQueryTest {

    private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-11-02T00:00:00Z");
    private static final Instant T = Instant.parse("2026-11-01T12:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminRows rows;
    private final MetricWindow window = new MetricWindow(FROM, TO);
    private UUID team;

    @BeforeEach
    void setUp() {
        rows = new AdminRows(jdbc);
        TeamCleanup.delete(jdbc, "TRUE");
        rows.clear();
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
    }

    @Test
    @DisplayName("지운 일정: 길·사람·출처·걸린 때를 묶어 세고, 기간 밖·살아 있는·시험 계정 일정은 빠진다")
    void countsDeletedSchedules() {
        UUID owner = rows.user(FROM.minus(Duration.ofDays(60)));
        UUID other = rows.user(FROM.minus(Duration.ofDays(60)));
        UUID tester = rows.user(FROM.minus(Duration.ofDays(60)));
        rows.markTest(tester);

        // Omni가 만들고 10분 만에 주인이 앱에서 지움
        deleted(schedule(owner, "AI", T.minus(Duration.ofMinutes(10))), T, "APP", owner);
        // Omni가 만들고 3일 만에 제안 반영으로 지움
        deleted(schedule(owner, "AI", T.minus(Duration.ofDays(3))), T, "PROPOSAL", owner);
        // 손으로 만들고 2시간 만에 다른 사람이 지움(모임)
        deleted(schedule(owner, "MANUAL", T.minus(Duration.ofHours(2))), T, "APP", other);
        // 캘린더에서 가져와 40일 만에 동기화가 지움(사람 없음)
        deleted(schedule(owner, "CALENDAR_SERVER", T.minus(Duration.ofDays(40))), T, "SYNC", null);
        // 빠지는 것: 기간 밖에 지움, 살아 있음, 시험 계정
        deleted(schedule(owner, "AI", FROM.minus(Duration.ofDays(2))), FROM.minus(Duration.ofDays(1)), "APP", owner);
        schedule(owner, "AI", T);
        deleted(schedule(tester, "AI", T.minus(Duration.ofMinutes(5))), T, "APP", tester);

        DeletedSchedules result = new GetDeletedSchedules(new JdbcDeletedSchedulesRepository(jdbc)).of(window, true);

        assertThat(result.total()).isEqualTo(4);
        assertThat(result.omni()).isEqualTo(2);
        assertThat(result.omniShare()).isEqualTo(0.5);
        assertThat(result.byVia())
                .extracting(DeletedVia::via, DeletedVia::total, DeletedVia::omni)
                .containsExactly(tuple("APP", 2L, 1L), tuple("PROPOSAL", 1L, 1L), tuple("SYNC", 1L, 0L));
        assertThat(result.byActor())
                .extracting(LabelCount::label, LabelCount::count)
                .containsExactly(tuple("OWNER", 2L), tuple("OTHER", 1L), tuple("SERVER", 1L));
        assertThat(result.byOrigin())
                .extracting(LabelCount::label, LabelCount::count)
                .containsExactly(
                        tuple("MANUAL", 1L),
                        tuple("AI", 2L),
                        tuple("CALENDAR_DEVICE", 0L),
                        tuple("CALENDAR_SERVER", 1L));
        assertThat(result.ages())
                .extracting(DeletionAge::bucket, DeletionAge::total, DeletionAge::omni)
                .containsExactly(
                        tuple("under_1h", 1L, 1L),
                        tuple("1h_1d", 1L, 0L),
                        tuple("1d_7d", 1L, 1L),
                        tuple("7d_30d", 0L, 0L),
                        tuple("over_30d", 1L, 0L));
        // 10분·120분·4320분·57600분 → 가운데 (120 + 4320) / 2
        assertThat(result.medianAgeMinutes()).isEqualTo(2220.0);
        assertThat(result.omniMedianAgeMinutes()).isEqualTo((10.0 + 4320.0) / 2);

        DeletedSchedules withTesters =
                new GetDeletedSchedules(new JdbcDeletedSchedulesRepository(jdbc)).of(window, false);
        assertThat(withTesters.total()).isEqualTo(5);
    }

    @Test
    @DisplayName("지운 것이 없으면 0과 빈 가운데 값이고, 칸은 자리를 지킨다")
    void emptyWindowKeepsSlots() {
        DeletedSchedules result = new GetDeletedSchedules(new JdbcDeletedSchedulesRepository(jdbc)).of(window, true);

        assertThat(result.total()).isZero();
        assertThat(result.omniShare()).isZero();
        assertThat(result.byVia()).isEmpty();
        assertThat(result.ages()).hasSize(DeletionAge.BUCKETS.size());
        assertThat(result.byOrigin()).hasSize(4);
        assertThat(result.medianAgeMinutes()).isNull();
    }

    @Test
    @DisplayName("챌린지 체크: 사람마다 한 줄을 세고 사람은 체크한 사람이다 — 모임 일정은 모임 성격으로 고른다")
    void countsChallengeChecksPerPerson() {
        UUID owner = rows.user(FROM.minus(Duration.ofDays(60)));
        UUID friend = rows.user(FROM.minus(Duration.ofDays(60)));
        UUID challenge = schedule(owner, "MANUAL", FROM.minus(Duration.ofDays(5)));
        jdbc.update("UPDATE schedules SET category_id = ? WHERE id = ?", category(owner, "CHALLENGE", 0), challenge);
        UUID todo = schedule(owner, "MANUAL", FROM.minus(Duration.ofDays(5)));
        jdbc.update("UPDATE schedules SET category_id = ? WHERE id = ?", category(owner, "TODO", 1), todo);
        UUID teamChallenge = schedule(owner, "MANUAL", FROM.minus(Duration.ofDays(5)));
        teamSchedule(teamChallenge, "CHALLENGE");

        check(challenge, owner, T);
        check(challenge, friend, T);
        check(teamChallenge, friend, T);
        check(todo, owner, T);
        check(challenge, owner, FROM.minus(Duration.ofDays(1)));

        FeatureItem item = new JdbcFeatureUsageRepository(jdbc).count(ServerFeature.CHALLENGE_CHECKS, window, true);

        assertThat(item.count()).isEqualTo(3);
        assertThat(item.users()).isEqualTo(2);
    }

    private UUID schedule(UUID userId, String origin, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, created_at)
                VALUES (?, ?, '\\x01'::bytea, ?, 'Asia/Seoul', ?)
                """,
                id,
                userId,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        if (!"MANUAL".equals(origin)) {
            jdbc.update("INSERT INTO schedule_origins (schedule_id, kind) VALUES (?, ?)", id, origin);
        }
        return id;
    }

    private void deleted(UUID scheduleId, Instant at, String via, UUID by) {
        jdbc.update(
                "UPDATE schedules SET deleted_at = ?, deleted_via = ?, deleted_by = ? WHERE id = ?",
                Timestamp.from(at),
                via,
                by,
                scheduleId);
    }

    private UUID category(UUID userId, String type, int slot) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type) VALUES (?, ?, ?, '#6366F2', ?, ?)",
                id,
                userId,
                type.substring(0, 4) + id.toString().substring(0, 4),
                slot,
                type);
        return id;
    }

    private void teamSchedule(UUID scheduleId, String kind) {
        if (team == null) {
            team = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, '\\x01'::bytea, '#6366F2', now(), now())",
                    team);
        }
        jdbc.update(
                "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?, ?, ?, FALSE)",
                scheduleId,
                team,
                kind);
    }

    private void check(UUID scheduleId, UUID userId, Instant at) {
        jdbc.update(
                "INSERT INTO schedule_checks (schedule_id, occurred_on, user_id, checked_at) VALUES (?, ?, ?, ?)",
                scheduleId,
                java.sql.Date.valueOf(at.atZone(java.time.ZoneOffset.UTC).toLocalDate()),
                userId,
                Timestamp.from(at));
    }
}
