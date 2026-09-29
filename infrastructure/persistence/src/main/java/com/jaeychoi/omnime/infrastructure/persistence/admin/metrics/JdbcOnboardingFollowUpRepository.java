package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.time.Duration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFollowUpRepository;

/**
 * 기준 시각은 그 사람이 기간 안에 {@code anchor}를 <b>처음</b> 보낸 때다. 온보딩을 두 번 끝낸 사람의 뒤쪽
 * 완료를 기준으로 삼으면 그 사이의 가져오기가 "온보딩 전"으로 밀려난다.
 *
 * <p>뒤따른 이벤트는 기간 끝을 넘어도 센다. 기간은 누가 온보딩을 끝냈는지를 고르는 데만 쓴다.
 */
final class JdbcOnboardingFollowUpRepository implements OnboardingFollowUpRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcOnboardingFollowUpRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public FunnelStep countFollowedWithin(
            String stepName, String anchor, String follow, Duration within, MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        String sql =
                """
                WITH anchors AS (
                    SELECT e.user_id, min(e.occurred_at) AS anchored_at
                      FROM analytics_events e
                     WHERE e.occurred_at >= :from AND e.occurred_at < :to
                       AND e.name = :anchor
                       AND e.user_id IS NOT NULL
                """
                        + clause.sql()
                        + """

                     GROUP BY e.user_id)
                SELECT count(DISTINCT f.user_id) AS users, count(f.id) AS events
                  FROM anchors a
                  JOIN analytics_events f
                    ON f.user_id = a.user_id
                   AND f.name = :follow
                   AND f.occurred_at >= a.anchored_at
                   AND f.occurred_at < a.anchored_at + make_interval(secs => :withinSeconds)
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValue("anchor", anchor)
                .addValue("follow", follow)
                .addValue("withinSeconds", within.toSeconds())
                .addValues(clause.parameters());
        return jdbc.queryForObject(
                sql, parameters, (rs, index) -> new FunnelStep(stepName, rs.getLong("users"), rs.getLong("events")));
    }
}
