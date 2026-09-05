package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 퍼널은 읽기 전용 집계라 다른 운영 지표와 같이 {@link JdbcTemplate}로 읽는다.
 *
 * <p>기간 경계는 {@code >= from AND < to}로 통일한다. 반쯤 열린 구간이라 연속한 두 구간이 같은 행을
 * 두 번 세지 않는다.
 *
 * <p><b>사람 수는 {@code user_id}로 센다.</b> 익명 id가 아니다 — 로그인 전 이벤트를 잇기 위한 값이라
 * 한 사람이 기기마다 다른 값을 갖고, 그것으로 세면 같은 사람이 여럿으로 보인다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcFunnelRepository implements FunnelRepository {

    private final JdbcTemplate jdbc;

    /**
     * <b>한 건도 없는 단계도 0으로 자리를 지킨다.</b> 질의 결과에서 빠지면 화면에서 그 단계가 통째로
     * 사라지고, 그러면 "여기서 전부 이탈했다"와 "아직 아무도 오지 않았다"가 같아 보인다.
     */
    @Override
    public List<FunnelStep> countSteps(List<String> names, MetricWindow window) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        Map<String, FunnelStep> counted = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT name, count(DISTINCT user_id) AS users, count(*) AS events
                  FROM analytics_events
                 WHERE occurred_at >= ? AND occurred_at < ?
                   AND name = ANY (?)
                 GROUP BY name
                """,
                statement -> {
                    statement.setTimestamp(1, ts(window.from()));
                    statement.setTimestamp(2, ts(window.to()));
                    statement.setArray(
                            3, statement.getConnection().createArrayOf("text", names.toArray(String[]::new)));
                },
                resultSet -> {
                    while (resultSet.next()) {
                        String name = resultSet.getString("name");
                        counted.put(
                                name, new FunnelStep(name, resultSet.getLong("users"), resultSet.getLong("events")));
                    }
                    return null;
                });
        return names.stream()
                .map(name -> counted.getOrDefault(name, new FunnelStep(name, 0, 0)))
                .toList();
    }

    /**
     * 값이 없는 이벤트는 세지 않는다. {@code props}에 그 키가 없다는 것은 "값이 비었다"가 아니라
     * 그 이벤트가 이 축과 무관하다는 뜻이고, 빈 칸을 하나 만들어 두면 분해가 아니라 잡동사니가 된다.
     */
    @Override
    public List<FunnelValueCount> breakDownBy(String name, String propKey, MetricWindow window) {
        return jdbc.query(
                """
                SELECT props->>? AS value, count(DISTINCT user_id) AS users, count(*) AS events
                  FROM analytics_events
                 WHERE occurred_at >= ? AND occurred_at < ?
                   AND name = ?
                   -- jsonb의 존재 연산자(?)는 JDBC 플레이스홀더와 같은 글자라 드라이버가 자리표시자로
                   -- 읽는다. 같은 판정을 함수로 적어 그 충돌을 피한다.
                   AND jsonb_exists(props, ?)
                 GROUP BY value
                 ORDER BY events DESC, value
                """,
                (rs, index) -> new FunnelValueCount(rs.getString("value"), rs.getLong("users"), rs.getLong("events")),
                propKey,
                ts(window.from()),
                ts(window.to()),
                name,
                propKey);
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
