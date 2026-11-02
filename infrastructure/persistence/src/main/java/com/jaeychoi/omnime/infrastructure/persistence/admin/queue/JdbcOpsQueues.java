package com.jaeychoi.omnime.infrastructure.persistence.admin.queue;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.queue.FailedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.FailureReasonCount;
import com.jaeychoi.omnime.domain.admin.queue.InterpretationQueueStatus;
import com.jaeychoi.omnime.domain.admin.queue.OpsQueueRepository;
import com.jaeychoi.omnime.domain.admin.queue.QueuedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.QueuedMarketingPush;
import com.jaeychoi.omnime.domain.admin.queue.QueuedRosterSolveRun;
import com.jaeychoi.omnime.domain.admin.queue.QueuedSupportCase;
import com.jaeychoi.omnime.domain.admin.queue.RosterQueueStatus;

import lombok.RequiredArgsConstructor;

/**
 * 큐 목록. <b>질의마다 그것을 받치는 부분 색인이 있다</b> — 질의 옆 주석이 그 색인이다. 차례도 색인 차례 그대로라 정렬을 따로 하지 않는다.
 *
 * <p>상태 조건은 바인드 값이 아니라 글자로 박는다(값은 열거 이름뿐이다). 준비된 문장의 일반 계획은 바인드 값으로 부분 색인의 조건을 증명하지 못해
 * 표를 통째로 훑는 계획으로 넘어갈 수 있다 — 상태판 수집기({@code JdbcOpsQueueReadings})와 같은 까닭이다.
 *
 * <p>글 칸({@code last_error}·{@code failure}·{@code ops_reason}·초안)은 {@code SELECT}에 없다. 감추는 것이 응답 조립이 아니라 질의 자체다.
 */
@RequiredArgsConstructor
final class JdbcOpsQueues implements OpsQueueRepository {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<QueuedInterpretationJob> interpretationJobs(
            Set<InterpretationQueueStatus> statuses, Instant stuckBefore, int limit) {
        // idx_interpretation_jobs_queued (queued_at) WHERE status IN ('PENDING', 'RUNNING')
        return jdbc.query(
                """
                SELECT id, user_id, status, input_source, purpose, queued_at, started_at, attempts, retry_depth,
                       (status = 'RUNNING' AND started_at < :stuckBefore) AS stuck
                  FROM interpretation_jobs
                 WHERE status IN (%s)
                 ORDER BY queued_at
                 LIMIT :limit
                """
                        .formatted(literals(statuses)),
                new MapSqlParameterSource("stuckBefore", Timestamp.from(stuckBefore)).addValue("limit", limit),
                (rs, i) -> new QueuedInterpretationJob(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("status"),
                        rs.getString("input_source"),
                        rs.getString("purpose"),
                        instant(rs, "queued_at"),
                        instant(rs, "started_at"),
                        rs.getInt("attempts"),
                        rs.getInt("retry_depth"),
                        rs.getBoolean("stuck")));
    }

    @Override
    public List<FailureReasonCount> failureReasons(Instant since) {
        // idx_interpretation_jobs_failed_finished (finished_at) WHERE status IN ('NO_SCHEDULE', 'FAILED')
        return jdbc.query(
                """
                SELECT status, failure_reason, count(*) AS count
                  FROM interpretation_jobs
                 WHERE status IN ('NO_SCHEDULE', 'FAILED') AND finished_at >= :since
                 GROUP BY status, failure_reason
                 ORDER BY count DESC, status, failure_reason
                """,
                new MapSqlParameterSource("since", Timestamp.from(since)),
                (rs, i) -> new FailureReasonCount(
                        rs.getString("status"), rs.getString("failure_reason"), rs.getLong("count")));
    }

    @Override
    public List<FailedInterpretationJob> recentFailures(Instant since, int limit) {
        // idx_interpretation_jobs_failed_finished — 거꾸로 읽는다
        return jdbc.query(
                """
                SELECT id, user_id, status, failure_reason, input_source, purpose, queued_at, finished_at, attempts
                  FROM interpretation_jobs
                 WHERE status IN ('NO_SCHEDULE', 'FAILED') AND finished_at >= :since
                 ORDER BY finished_at DESC
                 LIMIT :limit
                """,
                new MapSqlParameterSource("since", Timestamp.from(since)).addValue("limit", limit),
                (rs, i) -> new FailedInterpretationJob(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("status"),
                        rs.getString("failure_reason"),
                        rs.getString("input_source"),
                        rs.getString("purpose"),
                        instant(rs, "queued_at"),
                        instant(rs, "finished_at"),
                        rs.getInt("attempts")));
    }

    @Override
    public List<QueuedRosterSolveRun> rosterSolveRuns(Set<RosterQueueStatus> statuses, Instant now, int limit) {
        // idx_roster_solve_runs_active (status, queued_at) WHERE status IN ('QUEUED', 'RUNNING') — 상태 둘을 함께 보면 열린 줄만 모아
        // 정렬한다(계산은 한 번에 하나라 열린 줄이 적다)
        return jdbc.query(
                """
                SELECT id, roster_id, kind, status, triggered_by, queued_at, started_at, lease_until, attempts,
                       time_limit_seconds, (status = 'RUNNING' AND lease_until < :now) AS lease_expired
                  FROM roster_solve_runs
                 WHERE status IN (%s)
                 ORDER BY queued_at
                 LIMIT :limit
                """
                        .formatted(literals(statuses)),
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("limit", limit),
                (rs, i) -> new QueuedRosterSolveRun(
                        rs.getObject("id", UUID.class),
                        rs.getObject("roster_id", UUID.class),
                        rs.getString("kind"),
                        rs.getString("status"),
                        rs.getString("triggered_by"),
                        instant(rs, "queued_at"),
                        instant(rs, "started_at"),
                        instant(rs, "lease_until"),
                        rs.getInt("attempts"),
                        rs.getInt("time_limit_seconds"),
                        rs.getBoolean("lease_expired")));
    }

    @Override
    public List<QueuedSupportCase> supportCases(int limit) {
        // 갈래마다 제 색인을 탄다 — 하나의 WHERE로 묶으면 조건이 넓어져 어느 부분 색인에도 들지 않는다.
        return jdbc.query(
                """
                SELECT * FROM (
                  -- idx_support_cases_work (state, created_at) WHERE state IN ('TRIAGING', 'INVESTIGATING')
                  (SELECT id, state AS lane, kind, state, topic, owner_id, created_at, triage_started_at, triage_attempts,
                          investigation_started_at
                     FROM support_cases WHERE state IN ('TRIAGING', 'INVESTIGATING')
                    ORDER BY created_at LIMIT :limit)
                  UNION ALL
                  -- idx_support_cases_unposted (created_at) WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL
                  (SELECT id, 'UNPOSTED' AS lane, kind, state, topic, owner_id, created_at, triage_started_at,
                          triage_attempts, investigation_started_at
                     FROM support_cases WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL
                    ORDER BY created_at LIMIT :limit)
                ) queued
                 ORDER BY created_at, id
                 LIMIT :limit
                """,
                new MapSqlParameterSource("limit", limit),
                (rs, i) -> new QueuedSupportCase(
                        rs.getObject("id", UUID.class),
                        QueuedSupportCase.Lane.valueOf(rs.getString("lane")),
                        rs.getString("kind"),
                        rs.getString("state"),
                        rs.getString("topic"),
                        rs.getObject("owner_id", UUID.class),
                        instant(rs, "created_at"),
                        instant(rs, "triage_started_at"),
                        rs.getInt("triage_attempts"),
                        instant(rs, "investigation_started_at")));
    }

    @Override
    public List<QueuedMarketingPush> marketingPush(Instant claimStaleBefore, int limit) {
        // idx_marketing_push_recipients_open (campaign_id, user_id) WHERE status IN ('PENDING', 'CLAIMED') — 남은 받는 사람만
        // 읽어
        // 보내기마다 묶는다
        return jdbc.query(
                """
                SELECT c.id, c.status, c.test, c.created_at,
                       r.pending, r.claimed, r.claim_stale, r.oldest_claimed_at
                  FROM (SELECT campaign_id,
                               count(*) FILTER (WHERE status = 'PENDING') AS pending,
                               count(*) FILTER (WHERE status = 'CLAIMED') AS claimed,
                               count(*) FILTER (WHERE status = 'CLAIMED' AND claimed_at < :claimStaleBefore) AS claim_stale,
                               min(claimed_at) FILTER (WHERE status = 'CLAIMED') AS oldest_claimed_at
                          FROM marketing_push_recipients
                         WHERE status IN ('PENDING', 'CLAIMED')
                         GROUP BY campaign_id) r
                  JOIN marketing_push_campaigns c ON c.id = r.campaign_id
                 ORDER BY c.created_at, c.id
                 LIMIT :limit
                """,
                new MapSqlParameterSource("claimStaleBefore", Timestamp.from(claimStaleBefore))
                        .addValue("limit", limit),
                (rs, i) -> new QueuedMarketingPush(
                        rs.getObject("id", UUID.class),
                        rs.getString("status"),
                        rs.getBoolean("test"),
                        instant(rs, "created_at"),
                        rs.getLong("pending"),
                        rs.getLong("claimed"),
                        rs.getLong("claim_stale"),
                        instant(rs, "oldest_claimed_at")));
    }

    /** 열거 이름을 따옴표로 감싸 잇는다. 사용자 값이 아니라 열거 상수라 글자로 박아도 된다. */
    private static String literals(Set<? extends Enum<?>> values) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("at least one status is required");
        }
        return values.stream().map(value -> "'" + value.name() + "'").sorted().collect(Collectors.joining(", "));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
