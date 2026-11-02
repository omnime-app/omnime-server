package com.jaeychoi.omnime.infrastructure.persistence.admin.snapshot;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotHistory;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsTrend;

/**
 * 추세 표 {@code ops_snapshots}. 쓰기는 주기(기본 30초)마다 한 줄과 보관이 지난 줄 지우기, 읽기는 하루치(30초 주기면 2,880줄)를 15분 칸으로 접은 최댓값이다. 모두 기본 키
 * ({@code captured_at})의 범위로만 닿는다.
 */
final class JdbcOpsSnapshotHistory implements OpsSnapshotHistory {

    /** 칸의 기준점. 칸이 언제나 정각·15분·30분·45분에서 시작한다. */
    private static final Timestamp ORIGIN = Timestamp.from(Instant.parse("2000-01-01T00:00:00Z"));

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcOpsSnapshotHistory(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(Instant capturedAt, Map<String, Long> gauges) {
        String json;
        try {
            json = objectMapper.writeValueAsString(gauges);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("ops snapshot gauges could not be serialized", failure);
        }
        // 두 대가 같은 순간에 쌓는 일은 잠금이 막는다. 그래도 겹치면 먼저 쓴 줄을 남긴다.
        jdbc.update(
                "INSERT INTO ops_snapshots (captured_at, gauges) VALUES (:at, CAST(:gauges AS jsonb))"
                        + " ON CONFLICT (captured_at) DO NOTHING",
                new MapSqlParameterSource()
                        .addValue("at", Timestamp.from(capturedAt))
                        .addValue("gauges", json));
    }

    @Override
    public int purgeBefore(Instant before) {
        return jdbc.update(
                "DELETE FROM ops_snapshots WHERE captured_at < :before",
                new MapSqlParameterSource("before", Timestamp.from(before)));
    }

    @Override
    public List<OpsTrend.TrendBucket> peaks(Instant from, Instant to, Duration bucket) {
        Map<Instant, Map<String, Long>> byStart = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT date_bin(CAST(:bucket AS interval), s.captured_at, :origin) AS start,
                       g.key AS name,
                       max(CAST(g.value AS bigint)) AS peak
                  FROM ops_snapshots s, jsonb_each_text(s.gauges) g
                 WHERE s.captured_at >= :from AND s.captured_at < :to
                 GROUP BY 1, 2
                 ORDER BY 1, 2
                """,
                new MapSqlParameterSource()
                        .addValue("bucket", bucket.toSeconds() + " seconds")
                        .addValue("origin", ORIGIN)
                        .addValue("from", Timestamp.from(from))
                        .addValue("to", Timestamp.from(to)),
                rs -> {
                    byStart.computeIfAbsent(rs.getTimestamp("start").toInstant(), start -> new LinkedHashMap<>())
                            .put(rs.getString("name"), rs.getLong("peak"));
                });
        List<OpsTrend.TrendBucket> buckets = new ArrayList<>(byStart.size());
        byStart.forEach((start, peaks) -> buckets.add(new OpsTrend.TrendBucket(start, peaks)));
        return buckets;
    }
}
