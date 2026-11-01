package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEvent;
import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEventRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 카탈로그 밖 이벤트의 이름별 건수. 이름과 수만 읽는다 — 속성은 열지 않는다.
 *
 * <p>{@code NOT IN}이라 (name, occurred_at) 색인의 이름 앞머리를 쓰지 못하고 기간 안의 행을 훑는다. 기간은 {@link MetricWindow}가 92일로
 * 막고, 이름이 끝없이 늘어나는 일(오타·옛 앱)에 대비해 많은 순 {@value #LIMIT}개까지만 준다.
 */
final class JdbcUnclassifiedEventRepository implements UnclassifiedEventRepository {

    static final int LIMIT = 200;

    private final NamedParameterJdbcTemplate jdbc;

    JdbcUnclassifiedEventRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public List<UnclassifiedEvent> countOutside(Set<String> known, MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValue("limit", LIMIT)
                .addValues(clause.parameters());
        // 빈 목록을 IN에 넣으면 문장이 깨진다. 카탈로그가 비는 일은 없지만(읽을 때 막는다) 여기서도 기대지 않는다.
        String outside = "";
        if (!known.isEmpty()) {
            outside = " AND e.name NOT IN (:known)";
            parameters.addValue("known", List.copyOf(known));
        }
        return jdbc.query(
                "SELECT e.name, count(*) AS n FROM analytics_events e"
                        + " WHERE e.occurred_at >= :from AND e.occurred_at < :to"
                        + outside
                        + clause.sql()
                        + " GROUP BY e.name ORDER BY n DESC, e.name LIMIT :limit",
                parameters,
                (rs, i) -> new UnclassifiedEvent(rs.getString("name"), rs.getLong("n")));
    }
}
