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

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.usage.ActiveUsersDay;
import com.jaeychoi.omnime.domain.admin.usage.ActiveVersusEngaged;
import com.jaeychoi.omnime.domain.admin.usage.ImportSourceOutcome;
import com.jaeychoi.omnime.domain.admin.usage.RetentionCohort;
import com.jaeychoi.omnime.domain.admin.usage.SubmitFailure;
import com.jaeychoi.omnime.domain.admin.usage.TabStat;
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

    private static final Instant FROM = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-09-08T00:00:00Z");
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

    /** 참여는 활성의 부분집합으로 센다. 활성으로 적히지 않은 사람의 이벤트는 비율을 1 위로 밀지 않는다. */
    @Test
    @DisplayName("참여는 같은 기간에 활성인 사람 중 참여 이벤트를 보낸 사람이다")
    void engagedUsersAreActiveUsersWhoSentAnEngagedEvent() {
        UUID engaged = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID browsing = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID notActive = user(Instant.parse("2026-08-01T00:00:00Z"));
        active(engaged, "2026-09-03");
        active(browsing, "2026-09-03");
        event(engaged, "proposal_accepted", INSIDE, "{}");
        event(browsing, "tab_viewed", INSIDE, "{}");
        event(notActive, "import_submitted", INSIDE, "{}");

        ActiveVersusEngaged summary =
                usage.activeVersusEngaged(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-09-07"), false);

        assertThat(summary).isEqualTo(ActiveVersusEngaged.of(2, 1));
        assertThat(usage.activeUsersByDay(LocalDate.parse("2026-09-03"), LocalDate.parse("2026-09-03"), false))
                .extracting(ActiveUsersDay::engaged)
                .containsExactly(2L);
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

    /** 머문 시간은 떠날 때 정해지므로 다음 tab_viewed의 prev_seconds를 prev_tab에 붙인다. */
    @Test
    @DisplayName("탭 조회는 tab으로, 머문 시간은 prev_tab으로 세고 숫자가 아닌 시간은 뺀다")
    void countsViewsByTabAndTimeByPreviousTab() {
        UUID user = user(Instant.parse("2026-08-01T00:00:00Z"));
        event(user, "tab_viewed", INSIDE, "{\"tab\":\"upcoming\"}");
        event(
                user,
                "tab_viewed",
                INSIDE.plusSeconds(10),
                "{\"tab\":\"calendar\",\"prev_tab\":\"upcoming\",\"prev_seconds\":10}");
        event(
                user,
                "tab_viewed",
                INSIDE.plusSeconds(40),
                "{\"tab\":\"upcoming\",\"prev_tab\":\"calendar\",\"prev_seconds\":30}");
        event(
                user,
                "tab_viewed",
                INSIDE.plusSeconds(50),
                "{\"tab\":\"inbox\",\"prev_tab\":\"upcoming\",\"prev_seconds\":\"oops\"}");

        assertThat(usage.tabViews(window(), EventFilter.none()))
                .containsExactlyInAnyOrder(
                        new TabStat("upcoming", 2, 1, 1, 10, 10),
                        new TabStat("calendar", 1, 1, 1, 30, 30),
                        new TabStat("inbox", 1, 1, 0, 0, 0));
    }

    @Test
    @DisplayName("첫 탭은 같은 세션에서 앱을 연 바로 다음에 본 탭이다")
    void firstTabIsTheTabViewedRightAfterForegrounding() {
        UUID user = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID session = UUID.randomUUID();
        event(user, "app_foregrounded", INSIDE, "{}", session);
        event(user, "tab_viewed", INSIDE.plusSeconds(1), "{\"tab\":\"upcoming\"}", session);
        event(user, "tab_viewed", INSIDE.plusSeconds(5), "{\"tab\":\"calendar\"}", session);
        UUID later = UUID.randomUUID();
        event(user, "app_foregrounded", INSIDE.plusSeconds(600), "{}", later);
        event(user, "tab_viewed", INSIDE.plusSeconds(601), "{\"tab\":\"inbox\"}", later);

        assertThat(usage.firstTabsAfterForeground(window(), EventFilter.none()))
                .containsExactly(new FunnelValueCount("inbox", 1, 1), new FunnelValueCount("upcoming", 1, 1));
    }

    @Test
    @DisplayName("가져오기 결과는 출처마다 합계와 모든 상태를 준다")
    void importOutcomesGiveTotalsAndEveryStatusPerSource() {
        UUID first = user(Instant.parse("2026-08-01T00:00:00Z"));
        UUID second = user(Instant.parse("2026-08-01T00:00:00Z"));
        job(first, "image", "DONE");
        job(first, "image", "HELD");
        job(second, "image", "DONE");
        job(second, "text", "FAILED");

        List<ImportSourceOutcome> outcomes = usage.importOutcomes(window(), false);

        assertThat(outcomes)
                .containsExactly(
                        new ImportSourceOutcome(
                                "image", 3, 2, List.of(new LabelCount("DONE", 2), new LabelCount("HELD", 1))),
                        new ImportSourceOutcome("text", 1, 1, List.of(new LabelCount("FAILED", 1))));
    }

    @Test
    @DisplayName("제출 실패는 출처 × 사유로 쪼개고 빠진 값은 (unknown)이다")
    void submitFailuresBreakDownBySourceAndReason() {
        UUID user = user(Instant.parse("2026-08-01T00:00:00Z"));
        event(user, "import_submit_failed", INSIDE, "{\"source\":\"camera\",\"reason\":\"network\"}");
        event(user, "import_submit_failed", INSIDE, "{\"source\":\"camera\",\"reason\":\"network\"}");
        event(user, "import_submit_failed", INSIDE, "{\"source\":\"text\"}");

        assertThat(usage.submitFailures(window(), EventFilter.none()))
                .containsExactly(
                        new SubmitFailure("camera", "network", 1, 2), new SubmitFailure("text", "(unknown)", 1, 1));
    }

    private static MetricWindow window() {
        return new MetricWindow(FROM, TO);
    }

    private void active(UUID userId, String day) {
        jdbc.update(
                "INSERT INTO user_daily_activity (user_id, day) VALUES (?, ?)",
                userId,
                Date.valueOf(LocalDate.parse(day)));
    }

    private void event(UUID userId, String name, Instant occurredAt, String props) {
        event(userId, name, occurredAt, props, null);
    }

    private void event(UUID userId, String name, Instant occurredAt, String props, UUID sessionId) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, props, session_id)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                name,
                Timestamp.from(occurredAt),
                props,
                sessionId);
    }

    private void job(UUID userId, String inputSource, String status) {
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                userId,
                inputSource,
                status,
                Timestamp.from(INSIDE));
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
