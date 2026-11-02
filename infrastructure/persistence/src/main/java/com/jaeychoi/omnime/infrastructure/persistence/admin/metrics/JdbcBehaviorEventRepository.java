package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.behavior.AbandonedEntry;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorStep;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 사용 행동 화면들이 함께 쓰는 앱 이벤트 집계. 기간은 퍼널과 같이 {@code >= from AND < to}다. */
final class JdbcBehaviorEventRepository implements BehaviorEventRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcBehaviorEventRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public Optional<Instant> measuredSince() {
        Timestamp first = jdbc.queryForObject(
                "SELECT min(received_at) FROM analytics_events", new MapSqlParameterSource(), Timestamp.class);
        return Optional.ofNullable(first).map(Timestamp::toInstant);
    }

    @Override
    public long activeUsers(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        Long users = jdbc.queryForObject(
                "SELECT count(DISTINCT e.user_id) FROM analytics_events e"
                        + " WHERE e.occurred_at >= :from AND e.occurred_at < :to"
                        + clause.sql(),
                parameters(window, clause),
                Long.class);
        return users == null ? 0 : users;
    }

    /**
     * 단계마다 CTE 하나({@code s<i>})를 두고 한 문장으로 센다. {@code s<i>}는 이 단계 이벤트 가운데 {@code s<i-1>}에 든 사람이 보낸
     * 것이다 — 시각은 비교하지 않는다. 한 건도 없는 단계도 0으로 자리를 지킨다.
     */
    @Override
    public List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter) {
        if (steps.isEmpty()) {
            return List.of();
        }
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        MapSqlParameterSource parameters = parameters(window, clause)
                .addValue(
                        "allNames",
                        steps.stream()
                                .flatMap(step -> step.events().stream())
                                .distinct()
                                .toList());
        StringBuilder sql = new StringBuilder("WITH base AS (SELECT e.user_id, e.name, e.props FROM analytics_events e")
                .append(" WHERE e.occurred_at >= :from AND e.occurred_at < :to AND e.name IN (:allNames)")
                .append(clause.sql())
                .append(")");
        for (int i = 0; i < steps.size(); i++) {
            BehaviorStep step = steps.get(i);
            parameters.addValue("name" + i, step.events());
            sql.append(", s")
                    .append(i)
                    .append(" AS (SELECT b.user_id FROM base b WHERE b.name IN (:name")
                    .append(i)
                    .append(")");
            if (step.propKey().isPresent()) {
                parameters.addValue("key" + i, step.propKey().get());
                parameters.addValue("value" + i, step.propValue().orElse(""));
                sql.append(" AND b.props->>:key").append(i).append(" = :value").append(i);
            }
            if (i > 0) {
                sql.append(" AND b.user_id IN (SELECT user_id FROM s")
                        .append(i - 1)
                        .append(")");
            }
            sql.append(")");
        }
        for (int i = 0; i < steps.size(); i++) {
            sql.append(i == 0 ? " " : " UNION ALL ")
                    .append("SELECT ")
                    .append(i)
                    .append(" AS step, count(DISTINCT user_id) AS users, count(*) AS events FROM s")
                    .append(i);
        }
        Map<Integer, long[]> counted = new HashMap<>();
        jdbc.query(sql.toString(), parameters, resultSet -> {
            counted.put(resultSet.getInt("step"), new long[] {resultSet.getLong("users"), resultSet.getLong("events")});
        });
        List<FunnelStep> result = new ArrayList<>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            long[] row = counted.getOrDefault(i, new long[] {0, 0});
            result.add(new FunnelStep(steps.get(i).name(), row[0], row[1]));
        }
        return result;
    }

    /** 앱은 {@code sent}를 불리언으로 싣는다. 텍스트로 꺼내면 {@code 'false'}다. */
    @Override
    public List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                "SELECT e.props->>'entry' AS entry, count(DISTINCT e.user_id) AS users, count(*) AS n"
                        + " FROM analytics_events e"
                        + " WHERE e.occurred_at >= :from AND e.occurred_at < :to"
                        + " AND e.name = 'conversation_closed' AND e.props->>'sent' = 'false'"
                        + " AND e.props->>'entry' IS NOT NULL"
                        + clause.sql()
                        + " GROUP BY entry ORDER BY n DESC, entry",
                parameters(window, clause),
                (rs, i) -> new AbandonedEntry(rs.getString("entry"), rs.getLong("users"), rs.getLong("n")));
    }

    private static MapSqlParameterSource parameters(MetricWindow window, EventFilterClause clause) {
        return new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValues(clause.parameters());
    }
}
