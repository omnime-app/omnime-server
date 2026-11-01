package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.feature.FeatureItem;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsageRepository;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 서버 기록으로 세는 기능 항목. 항목마다 {@code (건수, 사람)}을 내는 문장 하나다. 뜻은 {@link ServerFeature}에 있다. */
final class JdbcFeatureUsageRepository implements FeatureUsageRepository {

    private static final RequestSql JOB = new RequestSql("j");
    private static final ProposalSql PROPOSAL = new ProposalSql("p");

    private final NamedParameterJdbcTemplate jdbc;

    JdbcFeatureUsageRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public FeatureItem count(ServerFeature feature, MetricWindow window, boolean excludeTestUsers) {
        String sql = sql(feature) + " AND " + at(feature) + " >= :from AND " + at(feature) + " < :to"
                + EventFilterClause.excludingTestUsers(excludeTestUsers, userColumn(feature));
        return jdbc.queryForObject(
                sql,
                new MapSqlParameterSource()
                        .addValue("from", ts(window.from()))
                        .addValue("to", ts(window.to()))
                        .addValue("userSources", RequestSql.userSources()),
                (rs, i) -> new FeatureItem(feature.label(), FeatureItem.SERVER, rs.getLong("n"), rs.getLong("users")));
    }

    /** {@code SELECT … WHERE <조건>}까지. 기간과 시험 계정 조건은 뒤에 붙는다. 하루별 계열({@link JdbcFeatureTrendRepository})도 쓴다. */
    static String sql(ServerFeature feature) {
        return switch (feature) {
            case MEMO_REQUESTS -> "SELECT count(*) AS n, count(DISTINCT j.user_id) AS users FROM interpretation_jobs j WHERE "
                    + JOB.userRequest()
                    + " AND EXISTS (SELECT 1 FROM interpretation_job_messages m"
                    + " WHERE m.job_id = j.id AND m.memos_enc IS NOT NULL)";
            case SHARE_LINKS_CREATED -> "SELECT count(*) AS n, count(DISTINCT l.created_by) AS users FROM schedule_share_links l WHERE TRUE";
            case SHARE_JOINS -> "SELECT count(*) AS n, count(DISTINCT m.user_id) AS users FROM schedule_members m"
                    + " WHERE m.joined_via IS NOT NULL";
            case CALENDAR_ACCOUNTS_CONNECTED -> "SELECT count(*) AS n, count(DISTINCT c.user_id) AS users FROM calendar_connections c"
                    + " WHERE c.reader = 'SERVER'";
            case CALENDAR_EVENTS_LINKED -> "SELECT count(*) AS n, count(DISTINCT c.user_id) AS users FROM calendar_event_links l"
                    + " JOIN calendar_connections c ON c.id = l.connection_id"
                    + " WHERE c.reader = 'SERVER' AND l.state = 'LINKED'";
            case COURSE_STOPS_SAVED -> "SELECT count(*) AS n, count(DISTINCT s.user_id) AS users FROM schedule_course_stops cs"
                    + " JOIN schedules s ON s.id = cs.schedule_id WHERE TRUE";
            case COURSE_EDITS_REGISTERED -> "SELECT count(*) AS n, count(DISTINCT p.user_id) AS users FROM interpretations p"
                    + " WHERE p.type = 'EDIT_COURSE' AND " + PROPOSAL.registered();
                // 성격은 모임 일정이면 모임 성격, 아니면 종류(재설계의 ScheduleShape와 같다). 체크는 사람마다 한 줄이다.
            case CHALLENGE_CHECKS -> "SELECT count(*) AS n, count(DISTINCT c.user_id) AS users FROM schedule_checks c"
                    + " JOIN schedules s ON s.id = c.schedule_id"
                    + " LEFT JOIN team_schedules ts ON ts.schedule_id = s.id"
                    + " LEFT JOIN schedule_categories cat ON cat.id = s.category_id"
                    + " WHERE COALESCE(ts.kind, cat.type) = 'CHALLENGE'";
        };
    }

    static String at(ServerFeature feature) {
        return switch (feature) {
            case MEMO_REQUESTS -> "j.created_at";
            case SHARE_LINKS_CREATED -> "l.created_at";
            case SHARE_JOINS -> "m.joined_at";
            case CALENDAR_ACCOUNTS_CONNECTED -> "c.connected_at";
            case CALENDAR_EVENTS_LINKED -> "l.created_at";
            case COURSE_STOPS_SAVED -> "cs.created_at";
            case COURSE_EDITS_REGISTERED -> PROPOSAL.resolvedAt();
            case CHALLENGE_CHECKS -> "c.checked_at";
        };
    }

    static String userColumn(ServerFeature feature) {
        return switch (feature) {
            case MEMO_REQUESTS -> "j.user_id";
            case SHARE_LINKS_CREATED -> "l.created_by";
            case SHARE_JOINS -> "m.user_id";
            case CALENDAR_ACCOUNTS_CONNECTED, CALENDAR_EVENTS_LINKED -> "c.user_id";
            case COURSE_STOPS_SAVED -> "s.user_id";
            case CHALLENGE_CHECKS -> "c.user_id";
            case COURSE_EDITS_REGISTERED -> "p.user_id";
        };
    }
}
