package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.home.HomeMetricsRepository;
import com.jaeychoi.omnime.domain.admin.home.HourlyActivity;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 한눈에의 서버 기록 집계. "요청"과 "등록"의 조건은 {@link RequestSql}·{@link ProposalSql}이 든다. */
final class JdbcHomeMetricsRepository implements HomeMetricsRepository {

    private static final RequestSql JOB = new RequestSql("j");
    private static final ProposalSql PROPOSAL = new ProposalSql("p");

    private final NamedParameterJdbcTemplate jdbc;

    JdbcHomeMetricsRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public long countSignups(MetricWindow window, boolean excludeTestUsers) {
        return count(
                "SELECT count(*) FROM users u WHERE u.created_at >= :from AND u.created_at < :to"
                        + (excludeTestUsers ? " AND NOT u.is_test" : ""),
                parameters(window));
    }

    @Override
    public long countActiveUsers(MetricWindow window, boolean excludeTestUsers) {
        return countActiveUsers(jdbc, window, excludeTestUsers);
    }

    /** 기간이 걸친 UTC 날짜들. 끝은 반쯤 열린 경계라 자정에 딱 떨어지면 그 날은 들어가지 않는다. */
    static long countActiveUsers(NamedParameterJdbcTemplate jdbc, MetricWindow window, boolean excludeTestUsers) {
        Long value = jdbc.queryForObject(
                "SELECT count(DISTINCT a.user_id) FROM user_daily_activity a"
                        + " WHERE a.day BETWEEN :firstDay AND :lastDay"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id"),
                new MapSqlParameterSource()
                        .addValue("firstDay", Date.valueOf(LocalDate.ofInstant(window.from(), ZoneOffset.UTC)))
                        .addValue(
                                "lastDay",
                                Date.valueOf(LocalDate.ofInstant(window.to().minusNanos(1), ZoneOffset.UTC))),
                Long.class);
        return value == null ? 0L : value;
    }

    @Override
    public Tally userRequests(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                "SELECT count(DISTINCT j.user_id) AS users, count(*) AS n FROM interpretation_jobs j WHERE "
                        + JOB.userRequest()
                        + " AND j.created_at >= :from AND j.created_at < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id"),
                parameters(window),
                (rs, i) -> new Tally(rs.getLong("users"), rs.getLong("n")));
    }

    @Override
    public ProposalTally proposals(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                "SELECT count(*) AS proposals, count(*) FILTER (WHERE " + PROPOSAL.registered() + ") AS registered"
                        + " FROM interpretations p WHERE p.created_at >= :from AND p.created_at < :to AND "
                        + PROPOSAL.counted()
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "p.user_id"),
                parameters(window),
                (rs, i) -> new ProposalTally(rs.getLong("proposals"), rs.getLong("registered")));
    }

    /** 요청은 보낸 시각, 등록은 정해진 시각의 정시로 묶는다. */
    @Override
    public List<HourlyActivity> byHour(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT h, sum(requests) AS requests, sum(registrations) AS registrations FROM ("
                        + " SELECT date_trunc('hour', j.created_at) AS h, 1 AS requests, 0 AS registrations"
                        + " FROM interpretation_jobs j WHERE "
                        + JOB.userRequest()
                        + " AND j.created_at >= :from AND j.created_at < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "j.user_id")
                        + " UNION ALL"
                        + " SELECT date_trunc('hour', " + PROPOSAL.resolvedAt() + "), 0, 1"
                        + " FROM interpretations p WHERE " + PROPOSAL.registered()
                        + " AND " + PROPOSAL.resolvedAt() + " >= :from AND " + PROPOSAL.resolvedAt() + " < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "p.user_id")
                        + ") hourly GROUP BY h ORDER BY h",
                parameters(window),
                (rs, i) -> new HourlyActivity(
                        rs.getTimestamp("h").toInstant(), rs.getLong("requests"), rs.getLong("registrations")));
    }

    @Override
    public long countPendingOlderThan(Instant threshold) {
        return count(
                "SELECT count(*) FROM interpretation_jobs WHERE status = 'PENDING' AND created_at < :threshold",
                new MapSqlParameterSource("threshold", ts(threshold)));
    }

    @Override
    public long countRunningStartedBefore(Instant threshold) {
        return count(
                "SELECT count(*) FROM interpretation_jobs WHERE status = 'RUNNING' AND started_at < :threshold",
                new MapSqlParameterSource("threshold", ts(threshold)));
    }

    /**
     * {@code InquiryStatus}에 아직 RECEIVED 하나뿐이라 접수된 것이 곧 미답변이다. 답변 상태가 생기면 이 질의를 함께 고친다.
     */
    @Override
    public long countOpenInquiries() {
        return count("SELECT count(*) FROM inquiries WHERE status = 'RECEIVED'", new MapSqlParameterSource());
    }

    private long count(String sql, MapSqlParameterSource parameters) {
        Long value = jdbc.queryForObject(sql, parameters, Long.class);
        return value == null ? 0L : value;
    }

    private static MapSqlParameterSource parameters(MetricWindow window) {
        return new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValue("userSources", RequestSql.userSources());
    }
}
