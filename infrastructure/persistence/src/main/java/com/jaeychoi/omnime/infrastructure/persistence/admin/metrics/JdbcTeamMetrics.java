package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.behavior.TeamFunnelServerCounts;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.report.ModerationStats;
import com.jaeychoi.omnime.domain.admin.report.ModerationStatsRepository;
import com.jaeychoi.omnime.domain.admin.team.TeamStats;
import com.jaeychoi.omnime.domain.admin.team.TeamStatsRepository;

/**
 * 분석 › 모임의 서버 표 집계 — 퍼널의 마지막 단계(첫 멤버·가입 승인), 모임 현황, 신고·차단 현황. 앱 이벤트가 아니라 모임·신고·차단 표에서 센
 * 진실값이다. 시험 계정({@code users.is_test})은 모임장·신청자·사람 기준으로 뺀다.
 */
final class JdbcTeamMetrics implements TeamFunnelServerCounts, TeamStatsRepository, ModerationStatsRepository {

    private static final Duration RECENT = Duration.ofDays(7);
    private static final Duration TARGET = Duration.ofHours(24);

    private final NamedParameterJdbcTemplate jdbc;

    JdbcTeamMetrics(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public long ownersWithFirstMember(MetricWindow window, boolean excludeTestUsers) {
        return count(
                """
                SELECT count(DISTINCT o.user_id) FROM teams t
                  JOIN team_members o ON o.team_id = t.id AND o.role = 'OWNER' AND o.left_at IS NULL
                 WHERE t.created_at >= :from AND t.created_at < :to AND t.deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = t.id AND m.role = 'MEMBER' AND m.left_at IS NULL
                                  AND m.joined_at >= :from AND m.joined_at < :to)
                """
                        + notTest("o.user_id", excludeTestUsers),
                window(window));
    }

    @Override
    public long approvedApplicants(MetricWindow window, boolean excludeTestUsers) {
        return count(
                """
                SELECT count(DISTINCT r.user_id) FROM team_join_requests r
                 WHERE r.status = 'ACCEPTED' AND r.decided_at >= :from AND r.decided_at < :to
                """
                        + notTest("r.user_id", excludeTestUsers),
                window(window));
    }

    @Override
    public TeamStats count(Instant now, int freeTeamLimit, boolean excludeTestUsers) {
        String owner = notTest(
                "(SELECT m.user_id FROM team_members m WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL)",
                excludeTestUsers);
        MapSqlParameterSource params = new MapSqlParameterSource(
                        "since", now.minus(RECENT).atOffset(ZoneOffset.UTC))
                .addValue("now", now.atOffset(ZoneOffset.UTC))
                .addValue("limit", freeTeamLimit);
        Map<String, Object> states = jdbc.queryForMap(
                """
                SELECT count(*) FILTER (WHERE t.status = 'ACTIVE' AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL) AS active,
                       count(*) FILTER (WHERE t.status = 'ARCHIVED' AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL) AS archived,
                       count(*) FILTER (WHERE t.status = 'PENDING_DELETE' AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL)
                           AS pending_delete,
                       count(*) FILTER (WHERE t.moderated_hidden_at IS NOT NULL) AS hidden
                  FROM teams t WHERE t.deleted_at IS NULL
                """
                        + owner,
                params);
        Map<String, Long> buckets = new LinkedHashMap<>();
        List.of("1", "2", "3-5", "6-9", "10+").forEach(label -> buckets.put(label, 0L));
        jdbc.query(
                """
                SELECT CASE WHEN n = 1 THEN '1' WHEN n = 2 THEN '2' WHEN n <= 5 THEN '3-5' WHEN n <= 9 THEN '6-9'
                            ELSE '10+' END AS bucket, count(*) AS teams
                  FROM (SELECT (SELECT count(*) FROM team_members m WHERE m.team_id = t.id AND m.left_at IS NULL) AS n FROM teams t
                         WHERE t.status = 'ACTIVE' AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL
                """
                        + owner
                        + ") sized GROUP BY bucket",
                params,
                rs -> {
                    buckets.put(rs.getString("bucket"), rs.getLong("teams"));
                });
        List<TeamStats.Bucket> distribution = new ArrayList<>();
        buckets.forEach((label, teams) -> distribution.add(new TeamStats.Bucket(label, teams)));
        long recent = count(
                """
                SELECT count(*) FROM teams t
                 WHERE t.status = 'ACTIVE' AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL
                   AND EXISTS (SELECT 1 FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id WHERE ts.team_id = t.id
                                  AND s.deleted_at IS NULL
                                  AND (s.created_at >= :since OR (s.start_at >= :since AND s.start_at < :now)))
                """
                        + owner,
                params);
        long atLimit = count(
                """
                SELECT count(*) FROM (
                    SELECT u.id,
                           (SELECT count(*) FROM team_members m JOIN teams t ON t.id = m.team_id
                             WHERE m.user_id = u.id AND m.left_at IS NULL AND t.status IN ('ACTIVE', 'ARCHIVED') AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL)
                         + (SELECT count(*) FROM team_join_requests r JOIN teams t ON t.id = r.team_id
                             WHERE r.user_id = u.id AND r.status = 'PENDING' AND t.status = 'ACTIVE'
                               AND t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL) AS teams
                      FROM users u
                     WHERE u.deleted_at IS NULL
                """
                        + (excludeTestUsers ? " AND NOT u.is_test" : "")
                        + """
                       AND EXISTS (SELECT 1 FROM team_members m JOIN teams mt ON mt.id = m.team_id AND mt.deleted_at IS NULL WHERE m.user_id = u.id AND m.left_at IS NULL)
                ) counted WHERE teams >= :limit
                """,
                params);
        return new TeamStats(
                number(states.get("active")),
                number(states.get("archived")),
                number(states.get("pending_delete")),
                number(states.get("hidden")),
                distribution,
                recent,
                freeTeamLimit,
                atLimit);
    }

    @Override
    public ModerationStats count(MetricWindow window, Instant now) {
        MapSqlParameterSource params = window(window)
                .addValue("now", now.atOffset(ZoneOffset.UTC))
                .addValue("target", now.minus(TARGET).atOffset(ZoneOffset.UTC));
        List<LabelCount> byTarget = labels(
                """
                SELECT target_type AS label, count(*) AS n FROM reports
                 WHERE created_at >= :from AND created_at < :to GROUP BY target_type ORDER BY n DESC, label
                """,
                params);
        List<LabelCount> byReason = labels(
                """
                SELECT reason AS label, count(*) AS n FROM reports
                 WHERE created_at >= :from AND created_at < :to GROUP BY reason ORDER BY n DESC, label
                """,
                params);
        Map<String, Long> spans = new LinkedHashMap<>();
        List.of("under_1h", "1_6h", "6_24h", "1_3d", "over_3d").forEach(label -> spans.put(label, 0L));
        jdbc.query(
                """
                SELECT CASE WHEN took < interval '1 hour' THEN 'under_1h'
                            WHEN took < interval '6 hours' THEN '1_6h'
                            WHEN took < interval '24 hours' THEN '6_24h'
                            WHEN took < interval '3 days' THEN '1_3d'
                            ELSE 'over_3d' END AS label, count(*) AS n
                  FROM (SELECT resolved_at - created_at AS took FROM reports
                         WHERE resolved_at >= :from AND resolved_at < :to) resolved
                 GROUP BY label
                """,
                params,
                rs -> {
                    spans.put(rs.getString("label"), rs.getLong("n"));
                });
        List<LabelCount> timeToResolve = new ArrayList<>();
        spans.forEach((label, n) -> timeToResolve.add(new LabelCount(label, n)));
        long resolved = spans.values().stream().mapToLong(Long::longValue).sum();
        long within = spans.get("under_1h") + spans.get("1_6h") + spans.get("6_24h");
        Map<String, Object> now24 = jdbc.queryForMap(
                """
                SELECT count(*) FILTER (WHERE status = 'PENDING') AS pending,
                       count(*) FILTER (WHERE status = 'PENDING' AND created_at < :target) AS overdue
                  FROM reports
                """,
                params);
        Map<String, Object> blocks = jdbc.queryForMap(
                """
                SELECT count(*) FILTER (WHERE created_at >= :from AND created_at < :to) AS recent,
                       count(*) AS active
                  FROM user_blocks
                """,
                params);
        return new ModerationStats(
                window,
                byTarget,
                byReason,
                resolved,
                timeToResolve,
                resolved == 0 ? null : (double) within / resolved,
                number(now24.get("pending")),
                number(now24.get("overdue")),
                number(blocks.get("recent")),
                number(blocks.get("active")));
    }

    private List<LabelCount> labels(String sql, MapSqlParameterSource params) {
        return jdbc.query(sql, params, (rs, i) -> new LabelCount(rs.getString("label"), rs.getLong("n")));
    }

    private long count(String sql, MapSqlParameterSource params) {
        Long counted = jdbc.queryForObject(sql, params, Long.class);
        return counted == null ? 0 : counted;
    }

    private static MapSqlParameterSource window(MetricWindow window) {
        return new MapSqlParameterSource("from", window.from().atOffset(ZoneOffset.UTC))
                .addValue("to", window.to().atOffset(ZoneOffset.UTC));
    }

    private static String notTest(String userIdColumn, boolean excludeTestUsers) {
        return excludeTestUsers
                ? " AND NOT EXISTS (SELECT 1 FROM users tu WHERE tu.id = " + userIdColumn + " AND tu.is_test)"
                : "";
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
