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

import com.jaeychoi.omnime.domain.admin.usage.ActiveUsersDay;
import com.jaeychoi.omnime.domain.admin.usage.ActiveVersusEngaged;
import com.jaeychoi.omnime.domain.admin.usage.RetentionCohort;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;

/**
 * 사용량 집계. 다른 운영 지표와 같이 읽기 전용 SQL이다. 참여(일정 등록)의 뜻은 {@link ProposalSql#registrationsBetween}이
 * 든다.
 *
 * <p>날짜는 전부 UTC다. {@code user_daily_activity.day}가 UTC 날짜로 적히므로 이벤트 쪽도
 * {@code occurred_at AT TIME ZONE 'UTC'}로 맞춘다.
 */
final class JdbcUsageMetricsRepository implements UsageMetricsRepository {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcUsageMetricsRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /**
     * 30일 전까지의 활성 행을 한 번 읽어 두고 날짜마다 이동 구간을 센다. 활성 표는 사용자 × 활성 일수라
     * 92일 × 30일 창에서도 작다.
     */
    @Override
    public List<ActiveUsersDay> activeUsersByDay(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
        MapSqlParameterSource parameters = dayRange(firstDay, lastDay);
        return jdbc.query(
                """
                WITH days AS (
                    SELECT d::date AS day FROM generate_series(:firstDay::date, :lastDay::date, interval '1 day') d
                ),
                activity AS MATERIALIZED (
                    SELECT a.user_id, a.day FROM user_daily_activity a
                     WHERE a.day BETWEEN :firstDay::date - 29 AND :lastDay::date
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + """

                ),
                registrations AS (
                """
                        + ProposalSql.registrationsBetween("fromInstant", "toInstant")
                        + """

                ),
                engaged AS (
                    SELECT (r.at AT TIME ZONE 'UTC')::date AS day, count(DISTINCT r.user_id) AS users
                      FROM registrations r
                     WHERE TRUE
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "r.user_id")
                        + """

                     GROUP BY 1
                )
                SELECT d.day,
                       (SELECT count(*) FROM activity a WHERE a.day = d.day) AS dau,
                       (SELECT count(DISTINCT a.user_id) FROM activity a WHERE a.day BETWEEN d.day - 6 AND d.day) AS wau,
                       (SELECT count(DISTINCT a.user_id) FROM activity a WHERE a.day BETWEEN d.day - 29 AND d.day) AS mau,
                       COALESCE(en.users, 0) AS engaged
                  FROM days d
                  LEFT JOIN engaged en ON en.day = d.day
                 ORDER BY d.day
                """,
                parameters,
                (rs, i) -> ActiveUsersDay.of(
                        rs.getDate("day").toLocalDate(),
                        rs.getLong("dau"),
                        rs.getLong("wau"),
                        rs.getLong("mau"),
                        rs.getLong("engaged")));
    }

    /**
     * 참여(일정 등록)는 같은 기간에 활성으로 적힌 사람 안에서만 센다. 그래야 비율이 "연 사람 중 몇"으로 읽힌다. 등록의 뜻은
     * {@link ProposalSql#registrationsBetween}에 있다.
     */
    @Override
    public ActiveVersusEngaged activeVersusEngaged(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                """
                WITH active AS (
                    SELECT DISTINCT a.user_id FROM user_daily_activity a
                     WHERE a.day BETWEEN :firstDay::date AND :lastDay::date
                """
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + """

                ),
                registrations AS (
                """
                        + ProposalSql.registrationsBetween("fromInstant", "toInstant")
                        + """

                )
                SELECT (SELECT count(*) FROM active) AS active_users,
                       (SELECT count(DISTINCT r.user_id)
                          FROM registrations r
                          JOIN active ON active.user_id = r.user_id) AS engaged_users
                """,
                dayRange(firstDay, lastDay),
                (rs, i) -> ActiveVersusEngaged.of(rs.getLong("active_users"), rs.getLong("engaged_users")));
    }

    /** DN은 가입일 + N일 그 하루의 활성이다. 그 날이 아직 끝나지 않은 사람은 대상에서 뺀다. */
    @Override
    public List<RetentionCohort> retentionCohorts(
            Instant signupFrom, Instant signupTo, LocalDate today, boolean excludeTestUsers) {
        return jdbc.query(
                """
                WITH cohort AS (
                    SELECT u.id,
                           (u.created_at AT TIME ZONE 'UTC')::date AS signup_day,
                           date_trunc('week', u.created_at AT TIME ZONE 'UTC')::date AS week_start
                      FROM users u
                     WHERE u.created_at >= :signupFrom AND u.created_at < :signupTo
                """
                        + (excludeTestUsers ? " AND NOT u.is_test" : "")
                        + """

                )
                SELECT c.week_start,
                       count(*) AS users,
                       count(*) FILTER (WHERE c.signup_day + 1 < :today) AS d1_eligible,
                       count(*) FILTER (WHERE c.signup_day + 1 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 1))
                           AS d1_retained,
                       count(*) FILTER (WHERE c.signup_day + 7 < :today) AS d7_eligible,
                       count(*) FILTER (WHERE c.signup_day + 7 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 7))
                           AS d7_retained,
                       count(*) FILTER (WHERE c.signup_day + 30 < :today) AS d30_eligible,
                       count(*) FILTER (WHERE c.signup_day + 30 < :today AND EXISTS (
                           SELECT 1 FROM user_daily_activity a WHERE a.user_id = c.id AND a.day = c.signup_day + 30))
                           AS d30_retained
                  FROM cohort c
                 GROUP BY c.week_start
                 ORDER BY c.week_start
                """,
                new MapSqlParameterSource()
                        .addValue("signupFrom", ts(signupFrom))
                        .addValue("signupTo", ts(signupTo))
                        .addValue("today", Date.valueOf(today)),
                (rs, i) -> new RetentionCohort(
                        rs.getDate("week_start").toLocalDate(),
                        rs.getLong("users"),
                        RetentionCohort.Point.of(rs.getLong("d1_eligible"), rs.getLong("d1_retained")),
                        RetentionCohort.Point.of(rs.getLong("d7_eligible"), rs.getLong("d7_retained")),
                        RetentionCohort.Point.of(rs.getLong("d30_eligible"), rs.getLong("d30_retained"))));
    }

    private static MapSqlParameterSource dayRange(LocalDate firstDay, LocalDate lastDay) {
        return new MapSqlParameterSource()
                .addValue("firstDay", Date.valueOf(firstDay))
                .addValue("lastDay", Date.valueOf(lastDay))
                .addValue(
                        "fromInstant", ts(firstDay.atStartOfDay(ZoneOffset.UTC).toInstant()))
                .addValue(
                        "toInstant",
                        ts(lastDay.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
    }
}
