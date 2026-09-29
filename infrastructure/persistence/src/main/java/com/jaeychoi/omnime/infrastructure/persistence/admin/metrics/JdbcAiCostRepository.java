package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * AI 비용 집계. 원천은 사용량 장부({@code ai_usage_records}) 하나이고 기간은 부른 시각이다. 비용이 비어 있는 부름은 0으로 더한다
 * — 제공자가 알려 주지 않은 것이라 없는 비용이 아니지만, 지어내는 것보다 비어 있다고 따로 세는 쪽이 낫다({@code unpricedCalls}).
 */
final class JdbcAiCostRepository implements AiCostRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcAiCostRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public Totals totals(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                """
                SELECT COALESCE(sum(a.cost_usd) FILTER (WHERE NOT a.automatic), 0) AS user_initiated,
                       COALESCE(sum(a.cost_usd) FILTER (WHERE a.automatic), 0) AS automatic,
                       count(*) AS calls,
                       count(*) FILTER (WHERE a.cost_usd IS NULL) AS unpriced
                  FROM ai_usage_records a
                 WHERE a.called_at >= :from AND a.called_at < :to
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id"),
                parameters(window),
                (rs, i) -> new Totals(
                        rs.getBigDecimal("user_initiated"),
                        rs.getBigDecimal("automatic"),
                        rs.getLong("calls"),
                        rs.getLong("unpriced")));
    }

    @Override
    public List<DailyUsd> daily(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                """
                SELECT (a.called_at AT TIME ZONE 'UTC')::date AS day, COALESCE(sum(a.cost_usd), 0) AS usd
                  FROM ai_usage_records a
                 WHERE a.called_at >= :from AND a.called_at < :to
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + " GROUP BY day ORDER BY day",
                parameters(window),
                (rs, i) -> new DailyUsd(rs.getDate("day").toLocalDate(), rs.getBigDecimal("usd")));
    }

    @Override
    public List<PromptModelUsd> byPromptModel(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                """
                SELECT a.prompt, a.model, count(*) AS calls, COALESCE(sum(a.cost_usd), 0) AS usd
                  FROM ai_usage_records a
                 WHERE a.called_at >= :from AND a.called_at < :to
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + " GROUP BY a.prompt, a.model ORDER BY usd DESC, calls DESC, a.prompt, a.model",
                parameters(window),
                (rs, i) -> new PromptModelUsd(
                        rs.getString("prompt"), rs.getString("model"), rs.getLong("calls"), rs.getBigDecimal("usd")));
    }

    @Override
    public List<UserUsd> usersAtLeast(MetricWindow window, BigDecimal minimumUsd, boolean excludeTestUsers) {
        return jdbc.query(
                """
                SELECT a.user_id, COALESCE(sum(a.cost_usd), 0) AS usd
                  FROM ai_usage_records a
                 WHERE a.called_at >= :from AND a.called_at < :to
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + " GROUP BY a.user_id HAVING COALESCE(sum(a.cost_usd), 0) >= :minimum",
                parameters(window).addValue("minimum", minimumUsd),
                (rs, i) -> new UserUsd(rs.getObject("user_id", UUID.class), rs.getBigDecimal("usd")));
    }

    @Override
    public long countRequests(MetricWindow window, boolean excludeTestUsers) {
        Long value = jdbc.queryForObject(
                "SELECT count(*) FROM interpretation_jobs j WHERE j.created_at >= :from AND j.created_at < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id"),
                parameters(window),
                Long.class);
        return value == null ? 0L : value;
    }

    @Override
    public long countActiveUsers(MetricWindow window, boolean excludeTestUsers) {
        return JdbcHomeMetricsRepository.countActiveUsers(jdbc, window, excludeTestUsers);
    }

    private static MapSqlParameterSource parameters(MetricWindow window) {
        return new MapSqlParameterSource().addValue("from", ts(window.from())).addValue("to", ts(window.to()));
    }
}
