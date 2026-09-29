package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 퍼널은 읽기 전용 집계라 다른 운영 지표와 같이 SQL로 읽는다.
 *
 * <p>기간 경계는 {@code >= from AND < to}로 통일한다. 반쯤 열린 구간이라 연속한 두 구간이 같은 행을
 * 두 번 세지 않는다.
 *
 * <p><b>사람 수는 {@code user_id}로 센다.</b> 익명 id가 아니다 — 로그인 전 이벤트를 잇기 위한 값이라
 * 한 사람이 기기마다 다른 값을 갖고, 그것으로 세면 같은 사람이 여럿으로 보인다.
 */
final class JdbcFunnelRepository implements FunnelRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcFunnelRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /**
     * 단계마다 CTE 하나({@code s<i>})를 두고 한 문장으로 센다. 독립 모드는 각 CTE가 기간 안의 그 단계
     * 이벤트 전부이고, 같은 세션 모드는 앞 단계에 처음 온 시각({@code r<i-1>.reached_at}) 이후에 같은
     * 세션·같은 사용자가 보낸 것만 남긴다.
     *
     * <p>{@code GROUPING SETS ((name), ())}로 이벤트별 수와 단계 합계를 함께 읽는다 — 여러 이벤트로 된
     * 단계의 사람 수는 이벤트별 사람 수의 합이 아니다(한 사람이 둘 다 했을 수 있다).
     *
     * <p><b>한 건도 없는 단계도 0으로 자리를 지킨다.</b>
     */
    @Override
    public List<FunnelStep> countSteps(
            List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
        if (steps == null || steps.isEmpty()) {
            return List.of();
        }
        boolean sameSession = mode == FunnelMode.SAME_SESSION;
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValue(
                        "allNames",
                        steps.stream()
                                .flatMap(step -> step.events().stream())
                                .distinct()
                                .toList())
                .addValues(clause.parameters());

        StringBuilder sql = new StringBuilder("WITH base AS (SELECT e.name, e.user_id, e.session_id, e.occurred_at")
                .append(" FROM analytics_events e")
                .append(" WHERE e.occurred_at >= :from AND e.occurred_at < :to AND e.name IN (:allNames)")
                .append(sameSession ? " AND e.session_id IS NOT NULL" : "")
                .append(clause.sql())
                .append(")");
        for (int i = 0; i < steps.size(); i++) {
            parameters.addValue("step" + i, steps.get(i).events());
            sql.append(", s")
                    .append(i)
                    .append(" AS (SELECT b.name, b.user_id, b.session_id, b.occurred_at FROM base b");
            if (sameSession && i > 0) {
                sql.append(" JOIN r")
                        .append(i - 1)
                        .append(" r ON r.session_id = b.session_id AND r.user_id = b.user_id")
                        .append(" AND b.occurred_at >= r.reached_at");
            }
            sql.append(" WHERE b.name IN (:step").append(i).append("))");
            if (sameSession && i < steps.size() - 1) {
                sql.append(", r")
                        .append(i)
                        .append(" AS (SELECT session_id, user_id, min(occurred_at) AS reached_at FROM s")
                        .append(i)
                        .append(" GROUP BY session_id, user_id)");
            }
        }
        for (int i = 0; i < steps.size(); i++) {
            sql.append(i == 0 ? " " : " UNION ALL ")
                    .append("SELECT ")
                    .append(i)
                    .append(" AS step, name, GROUPING(name) AS total,")
                    .append(" count(DISTINCT user_id) AS users, count(*) AS events FROM s")
                    .append(i)
                    .append(" GROUP BY GROUPING SETS ((name), ())");
        }

        Map<Integer, FunnelValueCount> totals = new HashMap<>();
        Map<Integer, Map<String, FunnelValueCount>> parts = new HashMap<>();
        jdbc.query(sql.toString(), parameters, resultSet -> {
            int step = resultSet.getInt("step");
            String name = resultSet.getString("name");
            FunnelValueCount count =
                    new FunnelValueCount(name, resultSet.getLong("users"), resultSet.getLong("events"));
            if (resultSet.getInt("total") == 1) {
                totals.put(step, count);
            } else {
                parts.computeIfAbsent(step, ignored -> new HashMap<>()).put(name, count);
            }
        });

        List<FunnelStep> counted = new ArrayList<>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            FunnelStepDefinition definition = steps.get(i);
            FunnelValueCount total = totals.get(i);
            Map<String, FunnelValueCount> byName = parts.getOrDefault(i, Map.of());
            List<FunnelValueCount> stepParts = definition.composite()
                    ? definition.events().stream()
                            .map(event -> byName.getOrDefault(event, new FunnelValueCount(event, 0, 0)))
                            .toList()
                    : List.of();
            counted.add(new FunnelStep(
                    definition.name(),
                    total == null ? 0 : total.users(),
                    total == null ? 0 : total.events(),
                    stepParts));
        }
        return counted;
    }

    /**
     * 값이 없는 이벤트는 세지 않는다. {@code props}에 그 키가 없다는 것은 "값이 비었다"가 아니라
     * 그 이벤트가 이 축과 무관하다는 뜻이고, 빈 칸을 하나 만들어 두면 분해가 아니라 잡동사니가 된다.
     */
    @Override
    public List<FunnelValueCount> breakDownBy(String name, String propKey, MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                """
                SELECT e.props->>:key AS value, count(DISTINCT e.user_id) AS users, count(*) AS events
                  FROM analytics_events e
                 WHERE e.occurred_at >= :from AND e.occurred_at < :to
                   AND e.name = :name
                   -- jsonb의 존재 연산자(?)는 JDBC 플레이스홀더와 같은 글자라 드라이버가 자리표시자로
                   -- 읽는다. 같은 판정을 함수로 적어 그 충돌을 피한다.
                   AND jsonb_exists(e.props, :key)
                """
                        + clause.sql()
                        + """

                 GROUP BY value
                 ORDER BY events DESC, value
                """,
                new MapSqlParameterSource()
                        .addValue("key", propKey)
                        .addValue("from", ts(window.from()))
                        .addValue("to", ts(window.to()))
                        .addValue("name", name)
                        .addValues(clause.parameters()),
                (rs, index) -> new FunnelValueCount(rs.getString("value"), rs.getLong("users"), rs.getLong("events")));
    }

    static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
