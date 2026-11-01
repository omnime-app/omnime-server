package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.registration.DeletedSchedulesRepository;
import com.jaeychoi.omnime.domain.admin.registration.DeletedVia;
import com.jaeychoi.omnime.domain.admin.registration.DeletionAge;

/**
 * 지운 일정 집계. 지움 표시({@code deleted_at})가 기간 안인 일정을 출처 곁 줄({@code schedule_origins}, 없으면 MANUAL)과 이어 센다. 일정
 * 줄·제목·사람은 내보내지 않고 묶음 수만 낸다. 시험 계정은 일정 주인으로 거른다 — 주인이 없는 일정(넘길 사람 없이 남은 모임 일정)은 센다.
 */
final class JdbcDeletedSchedulesRepository implements DeletedSchedulesRepository {

    /** 지운 일정과 그 출처. 지운 일정만 보는 지표라 {@code deleted_at}이 기간 조건이다. */
    private static final String DELETED = " FROM schedules s LEFT JOIN schedule_origins o ON o.schedule_id = s.id"
            + " WHERE s.deleted_at >= :from AND s.deleted_at < :to";

    private static final String OMNI = "o.kind = 'AI'";

    private static final String AGE = "(s.deleted_at - s.created_at)";

    private final NamedParameterJdbcTemplate jdbc;

    JdbcDeletedSchedulesRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public List<DeletedVia> byVia(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT s.deleted_via AS via, count(*) AS total, count(*) FILTER (WHERE " + OMNI + ") AS omni"
                        + DELETED + notTest(excludeTestUsers)
                        + " GROUP BY s.deleted_via ORDER BY total DESC, via",
                params(window),
                (rs, i) -> new DeletedVia(rs.getString("via"), rs.getLong("total"), rs.getLong("omni")));
    }

    @Override
    public List<LabelCount> byActor(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT CASE WHEN s.deleted_by IS NULL THEN 'SERVER'"
                        + " WHEN s.deleted_by = s.user_id THEN 'OWNER' ELSE 'OTHER' END AS actor, count(*) AS n"
                        + DELETED + notTest(excludeTestUsers)
                        + " GROUP BY actor",
                params(window),
                (rs, i) -> new LabelCount(rs.getString("actor"), rs.getLong("n")));
    }

    @Override
    public List<LabelCount> byOrigin(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT COALESCE(o.kind, 'MANUAL') AS origin, count(*) AS n"
                        + DELETED + notTest(excludeTestUsers)
                        + " GROUP BY origin",
                params(window),
                (rs, i) -> new LabelCount(rs.getString("origin"), rs.getLong("n")));
    }

    @Override
    public List<DeletionAge> ages(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT CASE WHEN " + AGE + " < interval '1 hour' THEN 'under_1h'"
                        + " WHEN " + AGE + " < interval '1 day' THEN '1h_1d'"
                        + " WHEN " + AGE + " < interval '7 days' THEN '1d_7d'"
                        + " WHEN " + AGE + " < interval '30 days' THEN '7d_30d'"
                        + " ELSE 'over_30d' END AS bucket,"
                        + " count(*) AS total, count(*) FILTER (WHERE " + OMNI + ") AS omni"
                        + DELETED + notTest(excludeTestUsers)
                        + " GROUP BY bucket",
                params(window),
                (rs, i) -> new DeletionAge(rs.getString("bucket"), rs.getLong("total"), rs.getLong("omni")));
    }

    @Override
    public Double medianAgeMinutes(MetricWindow window, boolean omniOnly, boolean excludeTestUsers) {
        return jdbc.queryForObject(
                "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM " + AGE + ") / 60)" + DELETED
                        + (omniOnly ? " AND " + OMNI : "") + notTest(excludeTestUsers),
                params(window),
                Double.class);
    }

    private static String notTest(boolean excludeTestUsers) {
        return EventFilterClause.excludingTestUsers(excludeTestUsers, "s.user_id");
    }

    private static MapSqlParameterSource params(MetricWindow window) {
        return new MapSqlParameterSource("from", ts(window.from())).addValue("to", ts(window.to()));
    }
}
