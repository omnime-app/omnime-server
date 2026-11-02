package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.registration.EntryConversion;
import com.jaeychoi.omnime.domain.admin.registration.GetAiRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationOutcomes;
import com.jaeychoi.omnime.domain.admin.registration.RequestSourceOutcome;

/**
 * 일정 등록 집계. 방문만 앱 이벤트이고 나머지는 서버 기록이다. 기간 경계는 {@code >= from AND < to}다.
 *
 * <p>방문에 요청을 잇는 규칙({@link RegistrationCounting})은 {@code anchors}(방문 기준 시각)와 {@code linked}(그 뒤 창 안의
 * 사용자 요청) 두 CTE가 전부다. 퍼널과 들어온 곳별 표가 같은 두 CTE를 쓴다 — 둘이 다르게 이으면 두 표의 요청 수가 어긋난다.
 */
final class JdbcRegistrationMetricsRepository implements RegistrationMetricsRepository {

    private static final String UNKNOWN_ENTRY = "(unknown)";

    private static final RequestSql JOB = new RequestSql("j");

    private final NamedParameterJdbcTemplate jdbc;

    JdbcRegistrationMetricsRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public List<FunnelStep> aiFunnel(
            MetricWindow window, RegistrationCounting counting, Optional<String> entry, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        MapSqlParameterSource parameters = linkParameters(window, counting, clause)
                .addValue(
                        "returnSeconds",
                        Duration.ofDays(GetAiRegistrations.RETURN_DAYS).toSeconds());
        entry.ifPresent(value -> parameters.addValue("entry", value));
        String sql = "WITH RECURSIVE "
                + visits(entry.isPresent(), clause)
                + ", anchors AS ("
                + (counting == RegistrationCounting.SESSION
                        ? "SELECT user_id, occurred_at AS opened_at FROM visits"
                        : "SELECT user_id, min(occurred_at) AS opened_at FROM visits GROUP BY user_id")
                + "), "
                + requests(filter.excludeTestUsers())
                + """
                , linked AS (
                    SELECT DISTINCT r.id, r.user_id, r.created_at
                      FROM requests r
                      JOIN anchors a
                        ON a.user_id = r.user_id
                       AND r.created_at >= a.opened_at
                       AND r.created_at < a.opened_at + make_interval(secs => :spanSeconds)
                ),
                roots AS (SELECT id, user_id FROM linked),
                """
                + RequestSql.rootOutcomes()
                + """
                , first_requests AS (
                    SELECT user_id, min(created_at) AS first_at FROM linked GROUP BY user_id
                ),
                returns AS (
                    SELECT j.user_id, j.id
                      FROM first_requests f
                      JOIN interpretation_jobs j
                        ON j.user_id = f.user_id
                       AND j.created_at > f.first_at
                       AND j.created_at < f.first_at + make_interval(secs => :returnSeconds)
                """
                + " WHERE "
                + JOB.userRequest()
                + """

                )
                SELECT 0 AS step, count(DISTINCT user_id) AS users, count(*) AS events FROM visits
                UNION ALL
                SELECT 1, count(DISTINCT user_id), count(*) FROM linked
                UNION ALL
                SELECT 2, count(DISTINCT l.user_id), count(*)
                  FROM linked l JOIN root_outcomes o ON o.root_id = l.id WHERE o.outcome = 'found'
                UNION ALL
                SELECT 3, count(DISTINCT l.user_id), count(*)
                  FROM linked l JOIN root_props rp ON rp.root_id = l.id WHERE rp.registered
                UNION ALL
                SELECT 4, count(DISTINCT user_id), count(*) FROM returns
                """;
        Map<Integer, long[]> counts = new HashMap<>();
        jdbc.query(sql, parameters, rs -> {
            counts.put(rs.getInt("step"), new long[] {rs.getLong("users"), rs.getLong("events")});
        });
        List<String> names = List.of("visited", "requested", "found", "registered", "returned");
        List<FunnelStep> steps = new ArrayList<>(names.size());
        for (int i = 0; i < names.size(); i++) {
            long[] count = counts.getOrDefault(i, new long[2]);
            steps.add(new FunnelStep(names.get(i), count[0], count[1]));
        }
        return List.copyOf(steps);
    }

    @Override
    public List<EntryConversion> entries(MetricWindow window, RegistrationCounting counting, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        String sql = "WITH "
                + visits(false, clause)
                + ", anchors AS ("
                + (counting == RegistrationCounting.SESSION
                        ? "SELECT user_id, entry, occurred_at AS opened_at FROM visits"
                        : "SELECT user_id, entry, min(occurred_at) AS opened_at FROM visits GROUP BY user_id, entry")
                + "), "
                + requests(filter.excludeTestUsers())
                + """
                , requesters AS (
                    SELECT DISTINCT a.entry, r.user_id
                      FROM requests r
                      JOIN anchors a
                        ON a.user_id = r.user_id
                       AND r.created_at >= a.opened_at
                       AND r.created_at < a.opened_at + make_interval(secs => :spanSeconds)
                )
                SELECT v.entry,
                       count(*) AS visits,
                       count(DISTINCT v.user_id) AS visitors,
                       (SELECT count(*) FROM requesters q WHERE q.entry = v.entry) AS requesters
                  FROM visits v
                 GROUP BY v.entry
                 ORDER BY visits DESC, v.entry
                """;
        return jdbc.query(
                sql,
                linkParameters(window, counting, clause),
                (rs, i) -> EntryConversion.of(
                        rs.getString("entry"), rs.getLong("visits"), rs.getLong("visitors"), rs.getLong("requesters")));
    }

    @Override
    public List<RequestSourceOutcome> sources(MetricWindow window, boolean excludeTestUsers) {
        String sql = "WITH RECURSIVE roots AS (SELECT j.id, j.user_id, "
                + JOB.method()
                + " AS source FROM interpretation_jobs j"
                + " WHERE j.retried_from_job_id IS NULL AND j.created_at >= :from AND j.created_at < :to"
                + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id")
                + "), "
                + RequestSql.rootOutcomes()
                + """
                SELECT r.source,
                       count(*) AS requests,
                       count(DISTINCT r.user_id) AS users,
                       count(*) FILTER (WHERE o.outcome = 'found') AS found,
                       count(*) FILTER (WHERE o.outcome = 'no_schedule') AS no_schedule,
                       count(*) FILTER (WHERE o.outcome = 'failed') AS failed,
                       count(*) FILTER (WHERE o.outcome = 'held') AS held,
                       count(*) FILTER (WHERE o.outcome = 'answered') AS answered,
                       count(*) FILTER (WHERE o.outcome = 'in_progress') AS in_progress,
                       COALESCE(sum(o.proposals), 0) AS proposals,
                       COALESCE(sum(o.registered), 0) AS registered
                  FROM roots r
                  JOIN root_outcomes o ON o.root_id = r.id
                 GROUP BY r.source
                 ORDER BY requests DESC, r.source
                """;
        return jdbc.query(
                sql,
                windowParameters(window),
                (rs, i) -> RequestSourceOutcome.of(
                        rs.getString("source"),
                        rs.getLong("requests"),
                        rs.getLong("users"),
                        rs.getLong("found"),
                        rs.getLong("no_schedule"),
                        rs.getLong("failed"),
                        rs.getLong("held"),
                        rs.getLong("answered"),
                        rs.getLong("in_progress"),
                        rs.getLong("proposals"),
                        rs.getLong("registered")));
    }

    @Override
    public RegistrationOutcomes outcomes(MetricWindow window, boolean excludeTestUsers) {
        String sql = "WITH RECURSIVE roots AS (SELECT j.id, j.user_id FROM interpretation_jobs j WHERE "
                + JOB.userRequest()
                + " AND j.created_at >= :from AND j.created_at < :to"
                + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id")
                + "), "
                + RequestSql.rootOutcomes()
                + """
                SELECT count(*) FILTER (WHERE tapped) AS tapped,
                       count(*) FILTER (WHERE automatic) AS automatic,
                       count(*) FILTER (WHERE edited) AS edited,
                       count(*) FILTER (WHERE rejected) AS rejected,
                       count(*) FILTER (WHERE pending) AS pending
                  FROM root_props
                 WHERE counted
                """;
        return jdbc.queryForObject(
                sql,
                windowParameters(window),
                (rs, i) -> RegistrationOutcomes.of(
                        rs.getLong("tapped"),
                        rs.getLong("automatic"),
                        rs.getLong("edited"),
                        rs.getLong("rejected"),
                        rs.getLong("pending")));
    }

    @Override
    public FunnelStep manualSchedules(String stepName, MetricWindow window, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                "SELECT count(DISTINCT s.user_id) AS users, count(*) AS events FROM schedules s"
                        + " WHERE NOT EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id) AND s.created_at >= :from AND s.created_at < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "s.user_id"),
                windowParameters(window),
                (rs, i) -> new FunnelStep(stepName, rs.getLong("users"), rs.getLong("events")));
    }

    /** 기간 안의 AI 화면 방문. 들어온 곳이 없는 이벤트는 {@code (unknown)}으로 모은다. */
    private static String visits(boolean entryFiltered, EventFilterClause clause) {
        return "visits AS (SELECT e.user_id, e.occurred_at, COALESCE(e.props->>'entry', '" + UNKNOWN_ENTRY
                + "') AS entry FROM analytics_events e"
                + " WHERE e.name = 'conversation_opened' AND e.occurred_at >= :from AND e.occurred_at < :to"
                + (entryFiltered ? " AND e.props->>'entry' = :entry" : "")
                + clause.sql()
                + ")";
    }

    /** 방문에 이어질 수 있는 사용자 요청. 기간 끝 가까이의 방문도 창만큼 뒤까지 본다. */
    private static String requests(boolean excludeTestUsers) {
        return "requests AS (SELECT j.id, j.user_id, j.created_at FROM interpretation_jobs j WHERE "
                + JOB.userRequest()
                + " AND j.created_at >= :from AND j.created_at < CAST(:to AS timestamptz) + make_interval(secs => :spanSeconds)"
                + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id")
                + ")";
    }

    private static MapSqlParameterSource linkParameters(
            MetricWindow window, RegistrationCounting counting, EventFilterClause clause) {
        return windowParameters(window)
                .addValue("spanSeconds", counting.span().toSeconds())
                .addValues(clause.parameters());
    }

    private static MapSqlParameterSource windowParameters(MetricWindow window) {
        return new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValue("userSources", RequestSql.userSources());
    }
}
