package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTimeRepository;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTimeSummary;
import com.jaeychoi.omnime.domain.admin.screentime.SessionLengthBucket;
import com.jaeychoi.omnime.domain.admin.screentime.TabDay;
import com.jaeychoi.omnime.domain.admin.screentime.TabTime;
import com.jaeychoi.omnime.domain.admin.screentime.TabTransition;

/**
 * 화면 머문 시간. 숫자 속성은 {@code jsonb_typeof = 'number'}인 것만 읽는다 — 앱이 다른 모양을 실어 보내도 캐스트가 문장 전체를
 * 깨뜨리지 않게. 하루는 UTC 날짜다(다른 운영 지표와 같다).
 */
final class JdbcScreenTimeRepository implements ScreenTimeRepository {

    /** 탭 체류 하나 — 다음 {@code tab_viewed}가 싣는 떠난 탭과 머문 초. 기록된 시각(떠난 때)으로 날을 정한다. */
    private static final String TAB_DWELL =
            """
            SELECT e.props->>'prev_tab' AS tab, (e.props->>'prev_seconds')::numeric AS seconds, e.occurred_at
              FROM analytics_events e
             WHERE e.occurred_at >= :from AND e.occurred_at < :to
               AND e.name = 'tab_viewed'
               AND e.props->>'prev_tab' IS NOT NULL
               AND jsonb_typeof(e.props->'prev_seconds') = 'number'
            """;

    /**
     * AI 체류 하나 — 같은 사용자·세션에서 {@code conversation_opened} 바로 다음 이벤트가 {@code conversation_closed}이고 그 사이가 상한 안인 것. 연 것과
     * 닫은 것이 같은 시각이면 연 것을 앞에 둔다. 기간 끝 직전에 연 방문의 닫기를 놓치지 않게 닫기는 끝 + 상한까지 읽는다.
     */
    private static final String AI_DWELL =
            """
            SELECT 'ai' AS tab, EXTRACT(EPOCH FROM (a.next_at - a.occurred_at)) AS seconds, a.occurred_at
              FROM (SELECT e.name, e.occurred_at,
                           lead(e.name) OVER w AS next_name, lead(e.occurred_at) OVER w AS next_at
                      FROM analytics_events e
                     WHERE e.occurred_at >= :from AND e.occurred_at < :aiUntil
                       AND e.name IN ('conversation_opened', 'conversation_closed')
                       AND e.session_id IS NOT NULL
            """;

    private static final String AI_DWELL_TAIL =
            """
                    WINDOW w AS (PARTITION BY e.user_id, e.session_id ORDER BY e.occurred_at, e.name = 'conversation_closed')) a
             WHERE a.name = 'conversation_opened' AND a.occurred_at < :to
               AND a.next_name = 'conversation_closed' AND a.next_at - a.occurred_at <= make_interval(secs => :aiLimitSeconds)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    JdbcScreenTimeRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public ScreenTimeSummary summary(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.queryForObject(
                """
                WITH ev AS (SELECT e.user_id, e.name, e.props, e.occurred_at FROM analytics_events e
                             WHERE e.occurred_at >= :from AND e.occurred_at < :to
                """
                        + clause.sql()
                        + """
                ),
                     opens AS (SELECT (props->>'foreground_seconds')::numeric AS seconds FROM ev
                                WHERE name = 'app_backgrounded' AND jsonb_typeof(props->'foreground_seconds') = 'number')
                SELECT (SELECT count(DISTINCT user_id) FROM ev) AS active_users,
                       (SELECT count(*) FROM (SELECT DISTINCT user_id, (occurred_at AT TIME ZONE 'UTC')::date FROM ev) d)
                           AS user_days,
                       (SELECT count(*) FROM opens) AS sessions,
                       (SELECT COALESCE(sum(seconds), 0) FROM opens) AS foreground_seconds,
                       (SELECT COALESCE(percentile_cont(0.5) WITHIN GROUP (ORDER BY seconds), 0) FROM opens)
                           AS median_session_seconds,
                       (SELECT count(*) FROM ev
                         WHERE name = 'tab_viewed' AND COALESCE(props->>'via', '') <> 'app_start') AS tab_moves
                """,
                parameters(window, clause),
                (rs, i) -> {
                    long userDays = rs.getLong("user_days");
                    long sessions = rs.getLong("sessions");
                    return new ScreenTimeSummary(
                            rs.getLong("active_users"),
                            ratio(rs.getDouble("foreground_seconds"), userDays),
                            rs.getDouble("median_session_seconds"),
                            ratio(sessions, userDays),
                            ratio(rs.getLong("tab_moves"), sessions));
                });
    }

    @Override
    public List<TabTime> tabs(MetricWindow window, EventFilter filter, Duration aiVisitLimit) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        MapSqlParameterSource parameters = aiParameters(window, clause, aiVisitLimit);
        Map<String, long[]> visits = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT e.props->>'tab' AS tab, count(*) AS visits, count(DISTINCT e.user_id) AS users
                  FROM analytics_events e
                 WHERE e.occurred_at >= :from AND e.occurred_at < :to
                   AND e.name = 'tab_viewed' AND e.props->>'tab' IS NOT NULL
                """
                        + clause.sql()
                        + """

                 GROUP BY tab
                UNION ALL
                SELECT 'ai', count(*), count(DISTINCT e.user_id)
                  FROM analytics_events e
                 WHERE e.occurred_at >= :from AND e.occurred_at < :to AND e.name = 'conversation_opened'
                """
                        + clause.sql(),
                parameters,
                resultSet -> {
                    visits.put(
                            resultSet.getString("tab"),
                            new long[] {resultSet.getLong("visits"), resultSet.getLong("users")});
                });
        Map<String, double[]> dwell = new LinkedHashMap<>();
        jdbc.query(
                "SELECT tab, COALESCE(sum(seconds), 0) AS total,"
                        + " COALESCE(percentile_cont(0.5) WITHIN GROUP (ORDER BY seconds), 0) AS median"
                        + " FROM ("
                        + dwellUnion(clause)
                        + ") d GROUP BY tab",
                parameters,
                resultSet -> {
                    dwell.put(
                            resultSet.getString("tab"),
                            new double[] {resultSet.getDouble("total"), resultSet.getDouble("median")});
                });

        List<String> tabs = new ArrayList<>(visits.keySet());
        dwell.keySet().stream().filter(tab -> !tabs.contains(tab)).forEach(tabs::add);
        return tabs.stream()
                // AI 줄은 한 건이 없어도 집계 줄로 돌아온다. 아무 일도 없던 자리는 비워 두고 채우기는 도메인이 한다.
                .filter(tab -> visits.getOrDefault(tab, new long[] {0, 0})[0] > 0 || dwell.containsKey(tab))
                .map(tab -> {
                    long[] visit = visits.getOrDefault(tab, new long[] {0, 0});
                    double[] seconds = dwell.getOrDefault(tab, new double[] {0, 0});
                    return new TabTime(tab, visit[0], visit[1], seconds[1], Math.round(seconds[0]), 0);
                })
                .toList();
    }

    @Override
    public List<SessionLengthBucket> sessionLengths(
            MetricWindow window, EventFilter filter, List<Integer> lowerBounds) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                SELECT lower_bound, count(*) AS sessions
                  FROM (SELECT (SELECT max(b) FROM unnest(ARRAY[:bounds]::int[]) b
                                 WHERE b <= (e.props->>'foreground_seconds')::numeric) AS lower_bound
                          FROM analytics_events e
                         WHERE e.occurred_at >= :from AND e.occurred_at < :to
                           AND e.name = 'app_backgrounded'
                           AND jsonb_typeof(e.props->'foreground_seconds') = 'number'
                """
                        + clause.sql()
                        + """
                ) s
                 WHERE lower_bound IS NOT NULL
                 GROUP BY lower_bound
                 ORDER BY lower_bound
                """,
                parameters(window, clause).addValue("bounds", lowerBounds),
                (rs, i) -> new SessionLengthBucket(rs.getInt("lower_bound"), rs.getLong("sessions")));
    }

    @Override
    public List<TabDay> daily(MetricWindow window, EventFilter filter, Duration aiVisitLimit) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                "SELECT (occurred_at AT TIME ZONE 'UTC')::date AS day, tab, COALESCE(sum(seconds), 0) AS seconds"
                        + " FROM ("
                        + dwellUnion(clause)
                        + ") d GROUP BY day, tab ORDER BY day, tab",
                aiParameters(window, clause, aiVisitLimit),
                (rs, i) -> new TabDay(
                        rs.getDate("day").toLocalDate(), rs.getString("tab"), Math.round(rs.getDouble("seconds"))));
    }

    @Override
    public List<TabTransition> transitions(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                SELECT e.props->>'prev_tab' AS from_tab, e.props->>'tab' AS to_tab, count(*) AS moves
                  FROM analytics_events e
                 WHERE e.occurred_at >= :from AND e.occurred_at < :to
                   AND e.name = 'tab_viewed' AND e.props->>'prev_tab' IS NOT NULL AND e.props->>'tab' IS NOT NULL
                """
                        + clause.sql()
                        + """

                 GROUP BY from_tab, to_tab
                 ORDER BY from_tab, moves DESC, to_tab
                """,
                parameters(window, clause),
                (rs, i) -> new TabTransition(rs.getString("from_tab"), rs.getString("to_tab"), rs.getLong("moves"), 0));
    }

    /** 탭 체류와 AI 체류를 {@code (tab, seconds, occurred_at)} 한 모양으로. 필터는 양쪽 모두에 건다. */
    private static String dwellUnion(EventFilterClause clause) {
        return TAB_DWELL + clause.sql() + " UNION ALL " + AI_DWELL + clause.sql() + AI_DWELL_TAIL;
    }

    private static MapSqlParameterSource parameters(MetricWindow window, EventFilterClause clause) {
        return new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValues(clause.parameters());
    }

    private static MapSqlParameterSource aiParameters(
            MetricWindow window, EventFilterClause clause, Duration aiVisitLimit) {
        return parameters(window, clause)
                .addValue("aiUntil", ts(window.to().plus(aiVisitLimit)))
                .addValue("aiLimitSeconds", (double) aiVisitLimit.toSeconds());
    }

    private static double ratio(double numerator, long denominator) {
        return denominator == 0 ? 0 : numerator / denominator;
    }
}
