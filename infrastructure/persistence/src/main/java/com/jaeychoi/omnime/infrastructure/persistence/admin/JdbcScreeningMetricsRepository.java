package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.JdbcOverviewMetricsRepository.ts;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.ScoreBucket;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcScreeningMetricsRepository implements ScreeningMetricsRepository {

    /** 점수 히스토그램 칸 너비. 임계값을 0.05 단위로 옮겨 보기 위한 해상도다. */
    private static final double BUCKET_WIDTH = 0.05;

    private final JdbcTemplate jdbc;

    @Override
    public List<LabelCount> countsByStatus(MetricWindow window) {
        return jdbc.query(
                """
                SELECT screening_status, count(*) AS n
                  FROM integration_received_messages
                 WHERE received_at >= ? AND received_at < ?
                 GROUP BY screening_status
                 ORDER BY screening_status
                """,
                (rs, i) -> new LabelCount(rs.getString("screening_status"), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }

    /**
     * 통과와 탈락을 같은 칸에서 함께 센다. 겹치는 구간이 어디인지가 임계값을 옮길 근거이고,
     * 둘을 따로 그리면 그 겹침이 보이지 않는다.
     *
     * <p>점수는 일정 앵커 유사도에서 잡담 앵커 유사도를 뺀 값이라 음수가 나온다. {@code floor}가
     * 음수에서도 아래로 내려가므로 칸 경계가 0을 사이에 두고 일정하다.
     */
    @Override
    public List<ScoreBucket> scoreHistogram(MetricWindow window) {
        return jdbc.query(
                """
                SELECT floor(relevance_score / ?) * ?                       AS lb,
                       count(*) FILTER (WHERE screening_status = 'ACCEPTED') AS accepted,
                       count(*) FILTER (WHERE screening_status = 'REJECTED') AS rejected
                  FROM integration_received_messages
                 WHERE received_at >= ? AND received_at < ? AND relevance_score IS NOT NULL
                 GROUP BY lb
                 ORDER BY lb
                """,
                (rs, i) -> new ScoreBucket(rs.getDouble("lb"), rs.getLong("accepted"), rs.getLong("rejected")),
                BUCKET_WIDTH,
                BUCKET_WIDTH,
                ts(window.from()),
                ts(window.to()));
    }

    /**
     * 선별을 통과시켜 해석까지 보냈는데 일정이 없었던 비율. AI 호출 비용이 그대로 버려진 자리다.
     *
     * <p>분모는 끝난 잡(DONE + NO_SCHEDULE)뿐이다. 아직 도는 잡을 분모에 넣으면 방금 들어온 것이
     * 많을수록 비율이 낮아 보인다.
     */
    @Override
    public double wastedRate(MetricWindow window) {
        Double value = jdbc.queryForObject(
                """
                SELECT COALESCE(
                           count(*) FILTER (WHERE j.status = 'NO_SCHEDULE')::float8
                           / NULLIF(count(*) FILTER (WHERE j.status IN ('DONE', 'NO_SCHEDULE')), 0), 0)
                  FROM interpretation_jobs j
                  JOIN integration_received_messages m ON m.id = j.source_message_id
                 WHERE j.created_at >= ? AND j.created_at < ? AND m.screening_status = 'ACCEPTED'
                """,
                Double.class,
                ts(window.from()),
                ts(window.to()));
        return value == null ? 0d : value;
    }

    @Override
    public List<LabelCount> countsByEmbeddingModel(MetricWindow window) {
        return jdbc.query(
                """
                SELECT embedding_model, count(*) AS n
                  FROM integration_received_messages
                 WHERE received_at >= ? AND received_at < ? AND embedding_model IS NOT NULL
                 GROUP BY embedding_model
                 ORDER BY n DESC
                """,
                (rs, i) -> new LabelCount(rs.getString("embedding_model"), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }
}
