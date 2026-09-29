package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.time.Duration;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.growth.ActivationRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 가입 코호트의 활성화. 코호트는 기간 안의 가입이고, 뒤따른 요청·등록은 가입 시각부터 {@code followUp} 안이면 기간 끝을 넘어도 센다.
 * 온보딩 완료는 시각을 가리지 않는다 — 가입보다 먼저 온보딩을 끝내는 것이 정상 흐름이다(로그인 전 온보딩).
 */
final class JdbcActivationRepository implements ActivationRepository {

    private static final RequestSql JOB = new RequestSql("j");
    private static final ProposalSql PROPOSAL = new ProposalSql("p");

    private final NamedParameterJdbcTemplate jdbc;

    JdbcActivationRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public Counts count(MetricWindow window, Duration followUp, Instant now, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        String within = " < c.created_at + make_interval(secs => :followSeconds)";
        String sql = "WITH cohort AS (SELECT u.id, u.created_at FROM users u"
                + " WHERE u.created_at >= :from AND u.created_at < :to"
                + (filter.excludeTestUsers() ? " AND NOT u.is_test" : "")
                + ")"
                + " SELECT count(*) AS signed_up,"
                + " count(*) FILTER (WHERE c.created_at + make_interval(secs => :followSeconds) <= :now) AS matured,"
                + " count(*) FILTER (WHERE EXISTS (SELECT 1 FROM analytics_events e"
                + " WHERE e.user_id = c.id AND e.name = 'onboarding_completed'" + clause.sql() + ")) AS onboarded,"
                + " count(*) FILTER (WHERE EXISTS (SELECT 1 FROM interpretation_jobs j WHERE j.user_id = c.id AND "
                + JOB.userRequest()
                + " AND j.created_at >= c.created_at AND j.created_at" + within + ")) AS first_request,"
                + " count(*) FILTER (WHERE EXISTS (SELECT 1 FROM schedules s WHERE s.user_id = c.id"
                + " AND s.source = 'MANUAL' AND s.created_at >= c.created_at AND s.created_at" + within + ")"
                + " OR EXISTS (SELECT 1 FROM interpretations p WHERE p.user_id = c.id AND " + PROPOSAL.registered()
                + " AND " + PROPOSAL.resolvedAt() + " >= c.created_at AND " + PROPOSAL.resolvedAt() + within
                + ")) AS first_registration"
                + " FROM cohort c";
        return jdbc.queryForObject(
                sql,
                new MapSqlParameterSource()
                        .addValue("from", ts(window.from()))
                        .addValue("to", ts(window.to()))
                        .addValue("now", ts(now))
                        .addValue("followSeconds", followUp.toSeconds())
                        .addValue("userSources", RequestSql.userSources())
                        .addValues(clause.parameters()),
                (rs, i) -> new Counts(
                        rs.getLong("signed_up"),
                        rs.getLong("matured"),
                        rs.getLong("onboarded"),
                        rs.getLong("first_request"),
                        rs.getLong("first_registration")));
    }
}
