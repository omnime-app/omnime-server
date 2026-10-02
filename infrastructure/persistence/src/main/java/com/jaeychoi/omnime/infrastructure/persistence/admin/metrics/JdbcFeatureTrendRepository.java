package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.feature.FeatureDay;
import com.jaeychoi.omnime.domain.admin.feature.FeatureTrendRepository;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 기능 항목의 UTC 하루별 계열. 서버 기록 항목은 {@link JdbcFeatureUsageRepository}의 항목 문장을 그대로 날짜로 묶는다 — 문장을 따로
 * 쓰면 항목의 뜻이 두 곳에 산다. 앱 이벤트는 퍼널과 같은 필터를 건다.
 */
final class JdbcFeatureTrendRepository implements FeatureTrendRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcFeatureTrendRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public List<FeatureDay> eventByDay(String event, MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                "SELECT (e.occurred_at AT TIME ZONE 'UTC')::date AS day, count(DISTINCT e.user_id) AS users,"
                        + " count(*) AS n FROM analytics_events e"
                        + " WHERE e.occurred_at >= :from AND e.occurred_at < :to AND e.name = :name"
                        + clause.sql()
                        + " GROUP BY 1 ORDER BY 1",
                new MapSqlParameterSource()
                        .addValue("from", ts(window.from()))
                        .addValue("to", ts(window.to()))
                        .addValue("name", event)
                        .addValues(clause.parameters()),
                (rs, i) -> new FeatureDay(rs.getDate("day").toLocalDate(), rs.getLong("users"), rs.getLong("n")));
    }

    /** 항목 문장은 모두 {@code "SELECT "}로 시작한다. 그 뒤에 날짜 열 하나를 끼우고, 항목의 표에 {@code day} 열이 있을 수 있어(코스 줄) 자리로 묶는다. */
    @Override
    public List<FeatureDay> serverByDay(ServerFeature feature, MetricWindow window, boolean excludeTestUsers) {
        String at = JdbcFeatureUsageRepository.at(feature);
        String sql = "SELECT (" + at + " AT TIME ZONE 'UTC')::date AS day, "
                + JdbcFeatureUsageRepository.sql(feature).substring("SELECT ".length())
                + " AND " + at + " >= :from AND " + at + " < :to"
                + EventFilterClause.excludingTestUsers(excludeTestUsers, JdbcFeatureUsageRepository.userColumn(feature))
                + " GROUP BY 1 ORDER BY 1";
        return jdbc.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("from", ts(window.from()))
                        .addValue("to", ts(window.to()))
                        .addValue("userSources", RequestSql.userSources()),
                (rs, i) -> new FeatureDay(rs.getDate("day").toLocalDate(), rs.getLong("users"), rs.getLong("n")));
    }
}
