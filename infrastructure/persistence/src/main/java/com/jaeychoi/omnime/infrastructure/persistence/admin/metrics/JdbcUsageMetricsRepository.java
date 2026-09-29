package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.usage.ActiveUsersDay;
import com.jaeychoi.omnime.domain.admin.usage.ActiveVersusEngaged;
import com.jaeychoi.omnime.domain.admin.usage.GetUsage;
import com.jaeychoi.omnime.domain.admin.usage.ImportSourceOutcome;
import com.jaeychoi.omnime.domain.admin.usage.RetentionCohort;
import com.jaeychoi.omnime.domain.admin.usage.SubmitFailure;
import com.jaeychoi.omnime.domain.admin.usage.TabStat;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;

/**
 * 사용량 집계. 다른 운영 지표와 같이 읽기 전용 SQL이다.
 *
 * <p>날짜는 전부 UTC다. {@code user_daily_activity.day}가 UTC 날짜로 적히므로 이벤트 쪽도
 * {@code occurred_at AT TIME ZONE 'UTC'}로 맞춘다.
 */
final class JdbcUsageMetricsRepository implements UsageMetricsRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcUsageMetricsRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /**
     * 30일 전까지의 활성 행을 한 번 읽어 두고 날짜마다 이동 구간을 센다. 활성 표는 사용자 × 활성 일수라
     * 92일 × 30일 창에서도 작다.
     */
    @Override
    public List<ActiveUsersDay> activeUsersByDay(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
        MapSqlParameterSource parameters =
                dayRange(firstDay, lastDay).addValue("engagedNames", GetUsage.ENGAGED_EVENTS);
        return jdbc.query(
                """
                WITH days AS (
                    SELECT d::date AS day FROM generate_series(:firstDay::date, :lastDay::date, interval '1 day') d
                ),
                activity AS MATERIALIZED (
                    SELECT a.user_id, a.day FROM user_daily_activity a
                     WHERE a.day BETWEEN :firstDay::date - 29 AND :lastDay::date
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + """

                ),
                engaged AS (
                    SELECT (e.occurred_at AT TIME ZONE 'UTC')::date AS day, count(DISTINCT e.user_id) AS users
                      FROM analytics_events e
                     WHERE e.occurred_at >= :fromInstant AND e.occurred_at < :toInstant
                       AND e.name IN (:engagedNames)
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "e.user_id")
                        + """

                     GROUP BY 1
                )
                SELECT d.day,
                       (SELECT count(*) FROM activity a WHERE a.day = d.day) AS dau,
                       (SELECT count(DISTINCT a.user_id) FROM activity a WHERE a.day BETWEEN d.day - 6 AND d.day) AS wau,
                       (SELECT count(DISTINCT a.user_id) FROM activity a WHERE a.day BETWEEN d.day - 29 AND d.day) AS mau,
                       COALESCE(en.users, 0) AS engaged
                  FROM days d
                  LEFT JOIN engaged en ON en.day = d.day
                 ORDER BY d.day
                """,
                parameters,
                (rs, i) -> ActiveUsersDay.of(
                        rs.getDate("day").toLocalDate(),
                        rs.getLong("dau"),
                        rs.getLong("wau"),
                        rs.getLong("mau"),
                        rs.getLong("engaged")));
    }

    /** 참여는 같은 기간에 활성으로 적힌 사람 안에서만 센다. 그래야 비율이 "연 사람 중 몇"으로 읽힌다. */
    @Override
    public ActiveVersusEngaged activeVersusEngaged(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                """
                WITH active AS (
                    SELECT DISTINCT a.user_id FROM user_daily_activity a
                     WHERE a.day BETWEEN :firstDay::date AND :lastDay::date
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + """

                )
                SELECT (SELECT count(*) FROM active) AS active_users,
                       (SELECT count(DISTINCT e.user_id)
                          FROM analytics_events e
                          JOIN active ON active.user_id = e.user_id
                         WHERE e.occurred_at >= :fromInstant AND e.occurred_at < :toInstant
                           AND e.name IN (:engagedNames)) AS engaged_users
                """,
                dayRange(firstDay, lastDay).addValue("engagedNames", GetUsage.ENGAGED_EVENTS),
                (rs, i) -> ActiveVersusEngaged.of(rs.getLong("active_users"), rs.getLong("engaged_users")));
    }

    /** DN은 가입일 + N일 그 하루의 활성이다. 그 날이 아직 끝나지 않은 사람은 대상에서 뺀다. */
    @Override
    public List<RetentionCohort> retentionCohorts(
            Instant signupFrom, Instant signupTo, LocalDate today, boolean excludeTestUsers) {
        return jdbc.query(
                """
                WITH cohort AS (
                    SELECT u.id,
                           (u.created_at AT TIME ZONE 'UTC')::date AS signup_day,
                           date_trunc('week', u.created_at AT TIME ZONE 'UTC')::date AS week_start
                      FROM users u
                     WHERE u.created_at >= :signupFrom AND u.created_at < :signupTo
                """
                        + (excludeTestUsers ? " AND NOT u.is_test" : "")
                        + """

                )
                SELECT c.week_start,
                       count(*) AS users,
                       count(*) FILTER (WHERE c.signup_day + 1 < :today) AS d1_eligible,
                       count(*) FILTER (WHERE c.signup_day + 1 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 1))
                           AS d1_retained,
                       count(*) FILTER (WHERE c.signup_day + 7 < :today) AS d7_eligible,
                       count(*) FILTER (WHERE c.signup_day + 7 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 7))
                           AS d7_retained,
                       count(*) FILTER (WHERE c.signup_day + 30 < :today) AS d30_eligible,
                       count(*) FILTER (WHERE c.signup_day + 30 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 30))
                           AS d30_retained
                  FROM cohort c
                 GROUP BY c.week_start
                 ORDER BY c.week_start
                """,
                new MapSqlParameterSource()
                        .addValue("signupFrom", ts(signupFrom))
                        .addValue("signupTo", ts(signupTo))
                        .addValue("today", Date.valueOf(today)),
                (rs, i) -> new RetentionCohort(
                        rs.getDate("week_start").toLocalDate(),
                        rs.getLong("users"),
                        RetentionCohort.Point.of(rs.getLong("d1_eligible"), rs.getLong("d1_retained")),
                        RetentionCohort.Point.of(rs.getLong("d7_eligible"), rs.getLong("d7_retained")),
                        RetentionCohort.Point.of(rs.getLong("d30_eligible"), rs.getLong("d30_retained"))));
    }

    /**
     * 조회 수는 {@code tab}으로, 머문 시간은 {@code prev_tab}으로 센다. 숫자가 아닌 {@code prev_seconds}는
     * 표본에서 뺀다 — 형 변환 하나가 질의 전체를 깨뜨리지 않게 한다.
     */
    @Override
    public List<TabStat> tabViews(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                WITH views AS (
                    SELECT e.user_id, e.props
                      FROM analytics_events e
                     WHERE e.occurred_at >= :from AND e.occurred_at < :to
                       AND e.name = 'tab_viewed'
                """
                        + clause.sql()
                        + """

                ),
                viewed AS (
                    SELECT props->>'tab' AS tab, count(*) AS views, count(DISTINCT user_id) AS users
                      FROM views WHERE jsonb_exists(props, 'tab')
                     GROUP BY 1
                ),
                timed AS (
                    SELECT props->>'prev_tab' AS tab,
                           count(*) AS samples,
                           avg((props->>'prev_seconds')::float8) AS avg_seconds,
                           percentile_cont(0.5) WITHIN GROUP (ORDER BY (props->>'prev_seconds')::float8) AS median_seconds
                      FROM views
                     WHERE jsonb_exists(props, 'prev_tab')
                       AND props->>'prev_seconds' ~ '^[0-9]+(\\.[0-9]+)?$'
                     GROUP BY 1
                )
                SELECT COALESCE(v.tab, t.tab) AS tab,
                       COALESCE(v.views, 0) AS views,
                       COALESCE(v.users, 0) AS users,
                       COALESCE(t.samples, 0) AS samples,
                       COALESCE(t.avg_seconds, 0) AS avg_seconds,
                       COALESCE(t.median_seconds, 0) AS median_seconds
                  FROM viewed v
                  FULL OUTER JOIN timed t ON t.tab = v.tab
                 ORDER BY views DESC, tab
                """,
                window(window).addValues(clause.parameters()),
                (rs, i) -> new TabStat(
                        rs.getString("tab"),
                        rs.getLong("views"),
                        rs.getLong("users"),
                        rs.getLong("samples"),
                        rs.getDouble("avg_seconds"),
                        rs.getDouble("median_seconds")));
    }

    /**
     * 사용자·세션마다 시간순으로 줄 세워 바로 앞 이벤트가 {@code app_foregrounded}인 {@code tab_viewed}만
     * 남긴다. 앱을 열고 탭을 한 번도 보지 않은 채 닫았으면 세지 않는다.
     */
    @Override
    public List<FunnelValueCount> firstTabsAfterForeground(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                SELECT t.props->>'tab' AS value, count(DISTINCT t.user_id) AS users, count(*) AS events
                  FROM (
                      SELECT e.name, e.user_id, e.props,
                             lag(e.name) OVER (
                                 PARTITION BY e.user_id, e.session_id ORDER BY e.occurred_at, e.received_at)
                                 AS previous_name
                        FROM analytics_events e
                       WHERE e.occurred_at >= :from AND e.occurred_at < :to
                         AND e.name IN ('app_foregrounded', 'tab_viewed')
                """
                        + clause.sql()
                        + """

                  ) t
                 WHERE t.name = 'tab_viewed' AND t.previous_name = 'app_foregrounded'
                   AND jsonb_exists(t.props, 'tab')
                 GROUP BY 1
                 ORDER BY events DESC, value
                """,
                window(window).addValues(clause.parameters()),
                (rs, i) -> new FunnelValueCount(rs.getString("value"), rs.getLong("users"), rs.getLong("events")));
    }

    /** 상태 목록을 닫지 않는다. 출처 합계와 상태별 수를 {@code GROUPING SETS} 한 번으로 읽는다. */
    @Override
    public List<ImportSourceOutcome> importOutcomes(MetricWindow window, boolean excludeTestUsers) {
        Map<String, long[]> totals = new LinkedHashMap<>();
        Map<String, List<LabelCount>> statuses = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT j.input_source, j.status, GROUPING(j.status) AS total,
                       count(*) AS jobs, count(DISTINCT j.user_id) AS users
                  FROM interpretation_jobs j
                 WHERE j.created_at >= :from AND j.created_at < :to
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id")
                        + """

                 GROUP BY GROUPING SETS ((j.input_source, j.status), (j.input_source))
                 ORDER BY GROUPING(j.status) DESC, count(*) DESC, j.input_source, j.status
                """,
                window(window),
                resultSet -> {
                    String source = resultSet.getString("input_source");
                    if (resultSet.getInt("total") == 1) {
                        totals.put(source, new long[] {resultSet.getLong("jobs"), resultSet.getLong("users")});
                    } else {
                        statuses.computeIfAbsent(source, ignored -> new ArrayList<>())
                                .add(new LabelCount(resultSet.getString("status"), resultSet.getLong("jobs")));
                    }
                });
        return totals.entrySet().stream()
                .map(entry -> new ImportSourceOutcome(
                        entry.getKey(),
                        entry.getValue()[0],
                        entry.getValue()[1],
                        statuses.getOrDefault(entry.getKey(), List.of())))
                .toList();
    }

    @Override
    public List<SubmitFailure> submitFailures(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                SELECT COALESCE(e.props->>'source', '(unknown)') AS source,
                       COALESCE(e.props->>'reason', '(unknown)') AS reason,
                       count(DISTINCT e.user_id) AS users,
                       count(*) AS events
                  FROM analytics_events e
                 WHERE e.occurred_at >= :from AND e.occurred_at < :to
                   AND e.name = 'import_submit_failed'
                """
                        + clause.sql()
                        + """

                 GROUP BY 1, 2
                 ORDER BY events DESC, source, reason
                """,
                window(window).addValues(clause.parameters()),
                (rs, i) -> new SubmitFailure(
                        rs.getString("source"), rs.getString("reason"), rs.getLong("users"), rs.getLong("events")));
    }

    private static MapSqlParameterSource window(MetricWindow window) {
        return new MapSqlParameterSource().addValue("from", ts(window.from())).addValue("to", ts(window.to()));
    }

    private static MapSqlParameterSource dayRange(LocalDate firstDay, LocalDate lastDay) {
        return new MapSqlParameterSource()
                .addValue("firstDay", Date.valueOf(firstDay))
                .addValue("lastDay", Date.valueOf(lastDay))
                .addValue(
                        "fromInstant", ts(firstDay.atStartOfDay(ZoneOffset.UTC).toInstant()))
                .addValue(
                        "toInstant",
                        ts(lastDay.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
    }
}
