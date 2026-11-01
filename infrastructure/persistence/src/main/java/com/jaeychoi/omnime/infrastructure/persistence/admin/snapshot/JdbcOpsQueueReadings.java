package com.jaeychoi.omnime.infrastructure.persistence.admin.snapshot;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.snapshot.OpsQueueReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;

/**
 * 상태판의 DB 값. <b>조건마다 그것을 받치는 부분 색인이 있다</b> — 질의 옆 주석이 그 색인이다. 부분 색인은 "아직 안 끝난 것"만 들고 있어 표가 쌓여도 이
 * 조회는 그만큼만 일한다. 색인이 없는 조건은 세지 않는다({@link OpsQueueReadings}).
 *
 * <p>표 하나에 질의 하나, 열은 스칼라 부질의다. 부질의마다 제 색인을 탄다 — 하나의 {@code WHERE}로 묶으면 조건이 넓어져 색인을 못 탄다.
 */
final class JdbcOpsQueueReadings implements OpsQueueReadings {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcOpsQueueReadings(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public OpsSnapshot.DatabaseReadings read(Cutoffs cutoffs) {
        MapSqlParameterSource at = new MapSqlParameterSource()
                .addValue("now", Timestamp.from(cutoffs.now()))
                .addValue("stuckBefore", Timestamp.from(cutoffs.interpretationStuckBefore()))
                .addValue("claimStaleBefore", Timestamp.from(cutoffs.marketingClaimStaleBefore()));
        return new OpsSnapshot.DatabaseReadings(
                interpretationJobs(at),
                rosterSolveRuns(at),
                supportCases(at),
                marketingPush(at),
                pollRooms(at),
                calendarConnections(at),
                pendingActions(at),
                integrationDisconnects(at));
    }

    private OpsSnapshot.InterpretationJobs interpretationJobs(MapSqlParameterSource at) {
        return jdbc.queryForObject(
                """
                SELECT
                  -- idx_interpretation_jobs_pending (created_at) WHERE status = 'PENDING'
                  (SELECT count(*) FROM interpretation_jobs WHERE status = 'PENDING') AS pending,
                  -- idx_interpretation_jobs_queued (queued_at) WHERE status IN ('PENDING', 'RUNNING')
                  (SELECT queued_at FROM interpretation_jobs WHERE status = 'PENDING'
                    ORDER BY queued_at LIMIT 1) AS oldest_pending,
                  -- idx_interpretation_jobs_running (started_at) WHERE status = 'RUNNING'
                  (SELECT count(*) FROM interpretation_jobs WHERE status = 'RUNNING') AS running,
                  (SELECT min(started_at) FROM interpretation_jobs WHERE status = 'RUNNING') AS oldest_running,
                  (SELECT count(*) FROM interpretation_jobs WHERE status = 'RUNNING' AND started_at < :stuckBefore) AS stuck,
                  -- idx_interpretation_jobs_waiting (user_id, charged_at) WHERE status = 'WAITING'
                  (SELECT count(*) FROM interpretation_jobs WHERE status = 'WAITING') AS waiting
                """,
                at,
                (rs, i) -> new OpsSnapshot.InterpretationJobs(
                        rs.getLong("pending"),
                        instant(rs, "oldest_pending"),
                        rs.getLong("running"),
                        instant(rs, "oldest_running"),
                        rs.getLong("stuck"),
                        rs.getLong("waiting")));
    }

    private OpsSnapshot.RosterSolveRuns rosterSolveRuns(MapSqlParameterSource at) {
        return jdbc.queryForObject(
                """
                SELECT
                  -- idx_roster_solve_runs_active (status, queued_at) WHERE status IN ('QUEUED', 'RUNNING')
                  (SELECT count(*) FROM roster_solve_runs WHERE status = 'QUEUED') AS queued,
                  (SELECT min(queued_at) FROM roster_solve_runs WHERE status = 'QUEUED') AS oldest_queued,
                  (SELECT count(*) FROM roster_solve_runs WHERE status = 'RUNNING') AS running,
                  (SELECT count(*) FROM roster_solve_runs WHERE status = 'RUNNING' AND lease_until < :now) AS lease_expired
                """,
                at,
                (rs, i) -> new OpsSnapshot.RosterSolveRuns(
                        rs.getLong("queued"),
                        instant(rs, "oldest_queued"),
                        rs.getLong("running"),
                        rs.getLong("lease_expired")));
    }

    private OpsSnapshot.SupportCases supportCases(MapSqlParameterSource at) {
        return jdbc.queryForObject(
                """
                SELECT
                  -- idx_support_cases_work (state, created_at) WHERE state IN ('TRIAGING', 'INVESTIGATING')
                  (SELECT count(*) FROM support_cases WHERE state = 'TRIAGING') AS triaging,
                  (SELECT min(created_at) FROM support_cases WHERE state = 'TRIAGING') AS oldest_triaging,
                  (SELECT count(*) FROM support_cases WHERE state = 'INVESTIGATING') AS investigating,
                  (SELECT min(created_at) FROM support_cases WHERE state = 'INVESTIGATING') AS oldest_investigating,
                  -- idx_support_cases_unposted (created_at) WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL
                  (SELECT count(*) FROM support_cases
                    WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL) AS unposted,
                  (SELECT min(created_at) FROM support_cases
                    WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL) AS oldest_unposted
                """,
                at,
                (rs, i) -> new OpsSnapshot.SupportCases(
                        rs.getLong("triaging"),
                        instant(rs, "oldest_triaging"),
                        rs.getLong("investigating"),
                        instant(rs, "oldest_investigating"),
                        rs.getLong("unposted"),
                        instant(rs, "oldest_unposted")));
    }

    private OpsSnapshot.MarketingPush marketingPush(MapSqlParameterSource at) {
        // idx_marketing_push_recipients_open (campaign_id, user_id) WHERE status IN ('PENDING', 'CLAIMED')
        return jdbc.queryForObject(
                """
                SELECT count(*) FILTER (WHERE status = 'PENDING') AS pending,
                       count(*) FILTER (WHERE status = 'CLAIMED') AS claimed,
                       count(*) FILTER (WHERE status = 'CLAIMED' AND claimed_at < :claimStaleBefore) AS claim_stale
                  FROM marketing_push_recipients
                 WHERE status IN ('PENDING', 'CLAIMED')
                """,
                at,
                (rs, i) -> new OpsSnapshot.MarketingPush(
                        rs.getLong("pending"), rs.getLong("claimed"), rs.getLong("claim_stale")));
    }

    private OpsSnapshot.PollRooms pollRooms(MapSqlParameterSource at) {
        // idx_integration_poll_rooms_due (next_poll_at)
        return jdbc.queryForObject(
                "SELECT count(*) AS due, min(next_poll_at) AS oldest_due FROM integration_poll_rooms"
                        + " WHERE next_poll_at <= :now",
                at,
                (rs, i) -> new OpsSnapshot.PollRooms(rs.getLong("due"), instant(rs, "oldest_due")));
    }

    private OpsSnapshot.CalendarConnections calendarConnections(MapSqlParameterSource at) {
        // idx_calendar_connections_due (last_synced_at NULLS FIRST) WHERE reader = 'SERVER' AND status = 'CONNECTED'
        return jdbc.queryForObject(
                """
                SELECT count(*) AS connected,
                       count(*) FILTER (WHERE last_synced_at IS NULL) AS never_synced,
                       min(last_synced_at) AS oldest_synced
                  FROM calendar_connections
                 WHERE reader = 'SERVER' AND status = 'CONNECTED'
                """,
                at,
                (rs, i) -> new OpsSnapshot.CalendarConnections(
                        rs.getLong("connected"), rs.getLong("never_synced"), instant(rs, "oldest_synced")));
    }

    private OpsSnapshot.PendingActions pendingActions(MapSqlParameterSource at) {
        // idx_ai_pending_actions_open (created_at) WHERE status IN ('PENDING', 'RUNNING') — V20261102_0100에서 더했다
        return jdbc.queryForObject(
                """
                SELECT count(*) FILTER (WHERE status = 'PENDING') AS pending,
                       min(created_at) FILTER (WHERE status = 'PENDING') AS oldest_pending,
                       count(*) FILTER (WHERE status = 'RUNNING') AS running
                  FROM ai_pending_actions
                 WHERE status IN ('PENDING', 'RUNNING')
                """,
                at,
                (rs, i) -> new OpsSnapshot.PendingActions(
                        rs.getLong("pending"), instant(rs, "oldest_pending"), rs.getLong("running")));
    }

    private OpsSnapshot.IntegrationDisconnects integrationDisconnects(MapSqlParameterSource at) {
        // idx_integration_connections_disconnect_due (disconnect_requested_at) WHERE disconnect_requested_at IS NOT
        // NULL
        return jdbc.queryForObject(
                "SELECT count(*) AS requested, min(disconnect_requested_at) AS oldest FROM integration_connections"
                        + " WHERE disconnect_requested_at IS NOT NULL",
                at,
                (rs, i) -> new OpsSnapshot.IntegrationDisconnects(rs.getLong("requested"), instant(rs, "oldest")));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
