package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcOverviewMetricsRepository.ts;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.Bucket;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.LatencyPercentiles;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.ModelOutcome;
import com.jaeychoi.omnime.domain.admin.metrics.ProposalKindOutcome;
import com.jaeychoi.omnime.domain.admin.metrics.SourceOutcome;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcInterpretationQualityRepository implements InterpretationQualityRepository {

    private final JdbcTemplate jdbc;

    /**
     * NO_SCHEDULE을 FAILED와 나눠 센다. 잡담에 일정이 없는 것은 실패가 아니라 정상이고, 메신저를
     * 물리면 이쪽이 대다수라 섞으면 성공률이 근거 없이 낮아 보인다.
     */
    @Override
    public List<SourceOutcome> outcomesBySource(MetricWindow window) {
        return jdbc.query(
                """
                SELECT input_source,
                       count(*) FILTER (WHERE status = 'DONE')                  AS done,
                       count(*) FILTER (WHERE status = 'NO_SCHEDULE')           AS no_schedule,
                       count(*) FILTER (WHERE status = 'FAILED')                AS failed,
                       count(*) FILTER (WHERE status IN ('PENDING', 'RUNNING', 'WAITING')) AS running
                  FROM interpretation_jobs
                 WHERE created_at >= ? AND created_at < ?
                 GROUP BY input_source
                                 -- Postgres는 출력 별칭을 ORDER BY의 식 안에서 쓰지 못한다. 네 FILTER의 합은
                 -- 어차피 그 그룹의 전체 행 수라 count(*)로 정렬한다.
                 ORDER BY count(*) DESC
                """,
                (rs, i) -> new SourceOutcome(
                        rs.getString("input_source"),
                        rs.getLong("done"),
                        rs.getLong("no_schedule"),
                        rs.getLong("failed"),
                        rs.getLong("running")),
                ts(window.from()),
                ts(window.to()));
    }

    /**
     * 0.0부터 0.1 간격 열 칸. 1.0은 마지막 칸(0.9)에 넣는다 — 값이 하나뿐인 열한 번째 칸을 만들면
     * 임계선을 그을 때 축이 어긋난다.
     */
    @Override
    public List<Bucket> confidenceHistogram(MetricWindow window) {
        return jdbc.query(
                """
                SELECT floor(LEAST(GREATEST(confidence, 0), 0.9999) * 10) / 10 AS lb, count(*) AS n
                  FROM interpretations
                 WHERE created_at >= ? AND created_at < ?
                 GROUP BY lb
                 ORDER BY lb
                """,
                (rs, i) -> new Bucket(rs.getDouble("lb"), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }

    /** NULL은 "물을 이유가 없었다" = 자동 반영이라 사유가 아니다. 세지 않는다. */
    @Override
    public List<LabelCount> reviewReasons(MetricWindow window) {
        return jdbc.query(
                """
                SELECT review_reason, count(*) AS n
                  FROM interpretations
                 WHERE created_at >= ? AND created_at < ? AND review_reason IS NOT NULL
                 GROUP BY review_reason
                 ORDER BY n DESC
                """,
                (rs, i) -> new LabelCount(rs.getString("review_reason"), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }

    /** 평균을 내지 않는다. 꼬리가 긴 분포라 평균은 늘 괜찮아 보이고, 사람이 겪는 것은 꼬리다. */
    @Override
    public LatencyPercentiles latency(MetricWindow window) {
        return jdbc.queryForObject(
                """
                SELECT COALESCE(percentile_cont(0.5) WITHIN GROUP (
                           ORDER BY EXTRACT(EPOCH FROM (finished_at - created_at))), 0) AS p50,
                       COALESCE(percentile_cont(0.95) WITHIN GROUP (
                           ORDER BY EXTRACT(EPOCH FROM (finished_at - created_at))), 0) AS p95
                  FROM interpretation_jobs
                 WHERE created_at >= ? AND created_at < ? AND finished_at IS NOT NULL
                """,
                (rs, i) -> new LatencyPercentiles(rs.getDouble("p50"), rs.getDouble("p95")),
                ts(window.from()),
                ts(window.to()));
    }

    @Override
    public double retryRate(MetricWindow window) {
        return ratio(
                """
                SELECT COALESCE(count(*) FILTER (WHERE retry_depth > 0)::float8 / NULLIF(count(*), 0), 0)
                  FROM interpretation_jobs
                 WHERE created_at >= ? AND created_at < ?
                """,
                window);
    }

    @Override
    public double truncatedRate(MetricWindow window) {
        return ratio(
                """
                SELECT COALESCE(count(*) FILTER (WHERE truncated)::float8 / NULLIF(count(*), 0), 0)
                  FROM interpretations
                 WHERE created_at >= ? AND created_at < ?
                """,
                window);
    }

    @Override
    public List<ModelOutcome> outcomesByModel(MetricWindow window) {
        return jdbc.query(
                """
                SELECT COALESCE(model, '(unknown)')          AS model,
                       COALESCE(prompt_version, '(unknown)') AS prompt_version,
                       count(*)                              AS n,
                       COALESCE(avg(confidence), 0)          AS avg_confidence
                  FROM interpretations
                 WHERE created_at >= ? AND created_at < ?
                 GROUP BY model, prompt_version
                 ORDER BY n DESC
                """,
                (rs, i) -> new ModelOutcome(
                        rs.getString("model"),
                        rs.getString("prompt_version"),
                        rs.getLong("n"),
                        rs.getDouble("avg_confidence")),
                ts(window.from()),
                ts(window.to()));
    }

    /**
     * 기간 안에 만들어진 제안을 조치별로. 등록·거절·대기의 뜻은 AI로 등록의 등록 결과와 같다({@link ProposalSql}) — 두 화면이
     * 같은 제안을 다르게 세면 숫자가 어긋난다.
     */
    @Override
    public List<ProposalKindOutcome> outcomesByKind(MetricWindow window) {
        ProposalSql p = new ProposalSql("p");
        return jdbc.query(
                "SELECT p.type,"
                        + " count(*) FILTER (WHERE " + p.registered() + ") AS registered,"
                        + " count(*) FILTER (WHERE " + p.rejected() + ") AS rejected,"
                        + " count(*) FILTER (WHERE " + p.pending() + ") AS pending"
                        + " FROM interpretations p"
                        + " WHERE p.created_at >= ? AND p.created_at < ? AND " + p.counted()
                        + " GROUP BY p.type ORDER BY count(*) DESC, p.type",
                (rs, i) -> ProposalKindOutcome.of(
                        rs.getString("type"), rs.getLong("registered"), rs.getLong("rejected"), rs.getLong("pending")),
                ts(window.from()),
                ts(window.to()));
    }

    private double ratio(String sql, MetricWindow window) {
        Double value = jdbc.queryForObject(sql, Double.class, ts(window.from()), ts(window.to()));
        return value == null ? 0d : value;
    }
}
