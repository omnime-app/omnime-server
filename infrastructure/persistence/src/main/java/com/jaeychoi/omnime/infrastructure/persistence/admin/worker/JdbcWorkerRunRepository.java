package com.jaeychoi.omnime.infrastructure.persistence.admin.worker;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;
import com.jaeychoi.omnime.domain.admin.worker.WorkerErrorSummary;
import com.jaeychoi.omnime.domain.admin.worker.WorkerFailure;
import com.jaeychoi.omnime.domain.admin.worker.WorkerKind;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRow;

/**
 * 워커 표. 쓰기는 문장 하나짜리 upsert다(실패면 이력 INSERT가 하나 더) — 트랜잭션을 열지 않고 자동 커밋으로 끝난다. 워커의 트랜잭션은 이 기록보다 먼저
 * 끝나 있다.
 */
final class JdbcWorkerRunRepository implements WorkerRunRepository {

    private static final String UPSERT_RUN =
            """
            INSERT INTO worker_runs (worker_name, kind, started_at, finished_at, outcome, processed, error_summary, updated_at)
            VALUES (:name, 'SCHEDULED', :startedAt, :finishedAt, :outcome, :processed, :errorSummary, :now)
            ON CONFLICT (worker_name) DO UPDATE SET
                kind = 'SCHEDULED',
                started_at = EXCLUDED.started_at,
                finished_at = EXCLUDED.finished_at,
                outcome = EXCLUDED.outcome,
                processed = EXCLUDED.processed,
                error_summary = EXCLUDED.error_summary,
                updated_at = EXCLUDED.updated_at
            """;

    private static final String INSERT_FAILURE =
            """
            INSERT INTO worker_run_failures (worker_name, started_at, finished_at, error_summary)
            VALUES (:name, :startedAt, :finishedAt, :errorSummary)
            """;

    private static final String UPSERT_BEAT =
            """
            INSERT INTO worker_runs (worker_name, kind, started_at, heartbeat_at, restart_count, connection_state,
                                     last_ready_at, last_resumed_at, updated_at)
            VALUES (:name, 'RESIDENT', :startedAt, :heartbeatAt, :restartCount, :connectionState,
                    :lastReadyAt, :lastResumedAt, :now)
            ON CONFLICT (worker_name) DO UPDATE SET
                kind = 'RESIDENT',
                started_at = EXCLUDED.started_at,
                heartbeat_at = EXCLUDED.heartbeat_at,
                restart_count = EXCLUDED.restart_count,
                connection_state = EXCLUDED.connection_state,
                last_ready_at = EXCLUDED.last_ready_at,
                last_resumed_at = EXCLUDED.last_resumed_at,
                updated_at = EXCLUDED.updated_at
            """;

    private final NamedParameterJdbcTemplate jdbc;

    JdbcWorkerRunRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(WorkerRunResult result, Instant now) {
        String summary = result.errorSummary().map(WorkerErrorSummary::text).orElse(null);
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("name", result.workerName())
                .addValue("startedAt", Timestamp.from(result.startedAt()))
                .addValue("finishedAt", Timestamp.from(result.finishedAt()))
                .addValue("outcome", result.outcome().name())
                .addValue("processed", result.processed().orElse(null))
                .addValue("errorSummary", summary)
                .addValue("now", Timestamp.from(now));
        jdbc.update(UPSERT_RUN, parameters);
        if (result.failed()) {
            parameters.addValue("errorSummary", summary == null ? "UnknownFailure: no summary" : summary);
            jdbc.update(INSERT_FAILURE, parameters);
        }
    }

    @Override
    public void beat(ResidentBeat beat, Instant now) {
        jdbc.update(
                UPSERT_BEAT,
                new MapSqlParameterSource()
                        .addValue("name", beat.workerName())
                        .addValue("startedAt", timestamp(beat.startedAt()))
                        .addValue("heartbeatAt", timestamp(beat.heartbeatAt()))
                        .addValue("restartCount", beat.restartCount())
                        .addValue("connectionState", beat.connectionState().orElse(null))
                        .addValue("lastReadyAt", timestamp(beat.lastReadyAt()))
                        .addValue("lastResumedAt", timestamp(beat.lastResumedAt()))
                        .addValue("now", Timestamp.from(now)));
    }

    @Override
    public List<WorkerRunRow> findAll() {
        return jdbc.query(
                """
                SELECT worker_name, kind, started_at, finished_at, outcome, processed, error_summary, heartbeat_at,
                       restart_count, connection_state, last_ready_at, last_resumed_at, updated_at
                  FROM worker_runs
                 ORDER BY worker_name
                """,
                (rs, i) -> new WorkerRunRow(
                        rs.getString("worker_name"),
                        WorkerKind.valueOf(rs.getString("kind")),
                        instant(rs, "started_at"),
                        instant(rs, "finished_at"),
                        Optional.ofNullable(rs.getString("outcome"))
                                .map(WorkerOutcome::valueOf)
                                .orElse(null),
                        (Integer) rs.getObject("processed"),
                        rs.getString("error_summary"),
                        instant(rs, "heartbeat_at"),
                        rs.getInt("restart_count"),
                        rs.getString("connection_state"),
                        instant(rs, "last_ready_at"),
                        instant(rs, "last_resumed_at"),
                        instant(rs, "updated_at")));
    }

    /** 워커마다 최근 몇 개. 이력은 7일치 실패뿐이라 작고, (worker_name, finished_at DESC) 색인을 탄다. */
    @Override
    public List<WorkerFailure> recentFailures(int perWorker) {
        return jdbc.query(
                """
                SELECT worker_name, started_at, finished_at, error_summary
                  FROM (SELECT f.*, row_number() OVER (PARTITION BY worker_name ORDER BY finished_at DESC, id DESC) AS n
                          FROM worker_run_failures f) ranked
                 WHERE n <= :perWorker
                 ORDER BY worker_name, finished_at DESC
                """,
                new MapSqlParameterSource("perWorker", perWorker),
                (rs, i) -> new WorkerFailure(
                        rs.getString("worker_name"),
                        instant(rs, "started_at"),
                        instant(rs, "finished_at"),
                        rs.getString("error_summary")));
    }

    @Override
    public int deleteFailuresBefore(Instant threshold) {
        return jdbc.update(
                "DELETE FROM worker_run_failures WHERE finished_at < :threshold",
                new MapSqlParameterSource("threshold", Timestamp.from(threshold)));
    }

    private static Timestamp timestamp(Optional<Instant> value) {
        return value.map(Timestamp::from).orElse(null);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
