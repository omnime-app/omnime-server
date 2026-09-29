package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 지표는 읽기 전용 집계라 JPA가 아니라 {@link JdbcTemplate}로 읽는다.
 *
 * <p>엔티티로 매핑할 것이 없다 — 돌아오는 것은 행이 아니라 숫자다. 집계를 엔티티로 실어 나르려면
 * 화면 모양의 엔티티를 만들어야 하고, 그러면 스키마가 아니라 화면이 영속성 모델을 정하게 된다.
 *
 * <p>기간 경계는 {@code >= from AND < to}로 통일한다. 반쯤 열린 구간이라 연속한 두 구간이
 * 같은 행을 두 번 세지 않는다 — 경계에 걸친 행이 통째로 빠지거나 겹치는 결함이 이 저장소에서
 * 이미 한 번 났다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcOverviewMetricsRepository implements OverviewMetricsRepository {

    private final JdbcTemplate jdbc;

    @Override
    public long countSignups(MetricWindow window) {
        return countIn("users", "created_at", window);
    }

    @Override
    public long countSchedulesCreated(MetricWindow window) {
        return countIn("schedules", "created_at", window);
    }

    @Override
    public List<LabelCount> countJobsByStatus(MetricWindow window) {
        return jdbc.query(
                """
                SELECT status, count(*) AS n
                  FROM interpretation_jobs
                 WHERE created_at >= ? AND created_at < ?
                 GROUP BY status
                 ORDER BY status
                """,
                (rs, i) -> new LabelCount(rs.getString("status"), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }

    @Override
    public long countPendingOlderThan(Instant threshold) {
        return count(
                "SELECT count(*) FROM interpretation_jobs WHERE status = 'PENDING' AND created_at < ?", ts(threshold));
    }

    @Override
    public long countRunningStartedBefore(Instant threshold) {
        return count(
                "SELECT count(*) FROM interpretation_jobs WHERE status = 'RUNNING' AND started_at < ?", ts(threshold));
    }

    /**
     * {@code InquiryStatus}에 아직 RECEIVED 하나뿐이라 접수된 것이 곧 미답변이다. 답변 상태가
     * 생기면 이 질의를 함께 고친다 — 그때까지는 이 숫자가 "밀린 문의"와 정확히 같다.
     */
    @Override
    public long countOpenInquiries() {
        return count("SELECT count(*) FROM inquiries WHERE status = 'RECEIVED'");
    }

    @Override
    public List<LabelCount> countJobsByHour(MetricWindow window) {
        return jdbc.query(
                """
                SELECT date_trunc('hour', created_at) AS h, count(*) AS n
                  FROM interpretation_jobs
                 WHERE created_at >= ? AND created_at < ?
                 GROUP BY h
                 ORDER BY h
                """,
                (rs, i) -> new LabelCount(rs.getTimestamp("h").toInstant().toString(), rs.getLong("n")),
                ts(window.from()),
                ts(window.to()));
    }

    private long countIn(String table, String column, MetricWindow window) {
        // 테이블·컬럼 이름은 이 클래스 안의 리터럴뿐이다. 바깥에서 들어오는 값이 아니다.
        return count(
                "SELECT count(*) FROM " + table + " WHERE " + column + " >= ? AND " + column + " < ?",
                ts(window.from()),
                ts(window.to()));
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
