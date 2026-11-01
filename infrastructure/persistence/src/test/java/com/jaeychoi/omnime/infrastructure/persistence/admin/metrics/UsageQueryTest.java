package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.usage.ActiveUsersDay;
import com.jaeychoi.omnime.domain.admin.usage.ActiveVersusEngaged;
import com.jaeychoi.omnime.domain.admin.usage.RetentionCohort;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 사용량 질의는 이동 구간, 날짜 산술, 창 함수, {@code GROUPING SETS}에 기대므로 실제 Postgres에서만
 * 확인할 수 있다. 틀리면 화면에 그럴듯한 숫자가 그대로 뜬다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class UsageQueryTest {

    private static final Instant INSIDE = Instant.parse("2026-09-03T10:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private UsageMetricsRepository usage;

    @BeforeEach
    void setUp() {
        usage = new JdbcUsageMetricsRepository(jdbc);
        jdbc.update("DELETE FROM interpretation_jobs");
        jdbc.update("DELETE FROM interpretations");
        jdbc.update("DELETE FROM schedules");
        jdbc.update("DELETE FROM analytics_events");
        jdbc.update("DELETE FROM user_daily_activity");
    }

    /** WAU·MAU는 그날로 끝나는 7일·30일이다. 같은 사람이 여러 날 와도 한 사람이다. */
    @Test
    @DisplayName("DAU는 그날, WAU와 MAU는 그날로 끝나는 이동 구간의 고유 사용자다")
    void countsDailyWeeklyAndMonthlyActiveUsersOverRollingWindows() {
        UUID regular = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID monthly = user(Instant.parse("2026-08-01T00:00:00Z"));
        active(regular, "2026-09-07");
        active(regular, "2026-09-05");
        active(monthly, "2026-08-20");

        List<ActiveUsersDay> days =
                usage.activeUsersByDay(LocalDate.parse("2026-09-06"), LocalDate.parse("2026-09-07"), false);

        assertThat(days)
                .extracting(ActiveUsersDay::day, ActiveUsersDay::dau, ActiveUsersDay::wau, ActiveUsersDay::mau)
                .containsExactly(
                        tuple(LocalDate.parse("2026-09-06"), 0L, 1L, 2L),
                        tuple(LocalDate.parse("2026-09-07"), 1L, 1L, 2L));
        assertThat(days.get(1).wauOverMau()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("시험 계정을 빼면 활성에서도 빠진다")
    void excludesTestUsersFromActivity() {
        UUID tester = user(Instant.parse("2026-08-01T00:00:00Z"));
        jdbc.update("UPDATE users SET is_test = TRUE WHERE id = ?", tester);
        active(tester, "2026-09-07");

        assertThat(usage.activeUsersByDay(LocalDate.parse("2026-09-07"), LocalDate.parse("2026-09-07"), true))
                .extracting(ActiveUsersDay::dau)
                .containsExactly(0L);
    }

    /**
     * 참여는 일정을 캘린더에 등록한 것이다(서버 기록). 요약은 활성의 부분집합으로 센다 — 활성으로 적히지 않은 사람의 등록은 비율을
     * 1 위로 밀지 않는다. 날마다의 참여는 활성과 따로 센다.
     */
    @Test
    @DisplayName("참여는 손으로 만든 일정이나 캘린더에 들어간 AI 제안이고, 요약은 활성인 사람 안에서 센다")
    void engagedUsersAreThoseWhoRegisteredASchedule() {
        UUID manual = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID accepted = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID browsing = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID notActive = user(Instant.parse("2026-08-01T00:00:00Z"));
        active(manual, "2026-09-03");
        active(accepted, "2026-09-03");
        active(browsing, "2026-09-03");
        schedule(manual, "MANUAL", INSIDE);
        schedule(browsing, "AI", INSIDE);
        proposal(accepted, "ACCEPTED", INSIDE);
        proposal(browsing, "PENDING", INSIDE);
        proposal(browsing, "REJECTED", INSIDE);
        schedule(notActive, "MANUAL", INSIDE);

        ActiveVersusEngaged summary =
                usage.activeVersusEngaged(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-09-07"), false);

        assertThat(summary).isEqualTo(ActiveVersusEngaged.of(3, 2));
        assertThat(usage.activeUsersByDay(LocalDate.parse("2026-09-03"), LocalDate.parse("2026-09-03"), false))
                .extracting(ActiveUsersDay::engaged)
                .containsExactly(3L);
    }

    /**
     * DN은 가입일 + N일 그 하루다. 그 날이 아직 끝나지 않은 사람은 대상에서 빠져야 최근 코호트의 비율이
     * 오지 않은 날 때문에 낮아 보이지 않는다.
     */
    @Test
    @DisplayName("리텐션은 가입 주로 묶고, 가입일 + N일의 활성을 끝난 날에 대해서만 센다")
    void groupsSignupsByWeekAndCountsExactDayRetentionForFinishedDaysOnly() {
        UUID back = user(Instant.parse("2026-09-01T09:00:00Z"));
        UUID gone = user(Instant.parse("2026-09-02T09:00:00Z"));
        UUID recent = user(Instant.parse("2026-09-09T09:00:00Z"));
        active(back, "2026-09-02");
        active(back, "2026-09-08");
        active(gone, "2026-09-04");
        active(recent, "2026-09-10");

        List<RetentionCohort> cohorts = usage.retentionCohorts(
                Instant.parse("2026-08-31T00:00:00Z"),
                Instant.parse("2026-09-14T00:00:00Z"),
                LocalDate.parse("2026-09-11"),
                false);

        assertThat(cohorts)
                .extracting(
                        RetentionCohort::weekStart, RetentionCohort::users, RetentionCohort::d1, RetentionCohort::d7)
                .containsExactly(
                        tuple(
                                LocalDate.parse("2026-08-31"),
                                2L,
                                RetentionCohort.Point.of(2, 1),
                                RetentionCohort.Point.of(2, 1)),
                        tuple(
                                LocalDate.parse("2026-09-07"),
                                1L,
                                RetentionCohort.Point.of(1, 1),
                                RetentionCohort.Point.of(0, 0)));
    }

    private void active(UUID userId, String day) {
        jdbc.update(
                "INSERT INTO user_daily_activity (user_id, day) VALUES (?, ?)",
                userId,
                Date.valueOf(LocalDate.parse(day)));
    }

    private void schedule(UUID userId, String source, Instant createdAt) {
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
        // 출처는 곁 줄이다(재설계 PR-E) — 손으로 만든 일정은 줄이 없다.
        if (!"MANUAL".equals(source)) {
            jdbc.update(
                    "INSERT INTO schedule_origins (schedule_id, kind) VALUES (?, ?)",
                    id,
                    "CALENDAR".equals(source) ? "CALENDAR_DEVICE" : source);
        }
    }

    private void proposal(UUID userId, String status, Instant createdAt) {
        jdbc.update(
                """
                INSERT INTO interpretations (id, user_id, confidence, status, created_at, resolved_at)
                VALUES (?, ?, 0.9, ?, ?, ?)
                """,
                UUID.randomUUID(),
                userId,
                status,
                Timestamp.from(createdAt),
                status.equals("PENDING") ? null : Timestamp.from(createdAt));
    }

    private UUID user(Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone, created_at) VALUES (?, ?, ?, ?)",
                id,
                "사용-" + id,
                "Asia/Seoul",
                Timestamp.from(createdAt));
        return id;
    }
}
