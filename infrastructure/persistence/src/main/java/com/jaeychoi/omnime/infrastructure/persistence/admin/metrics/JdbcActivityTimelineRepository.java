package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.activity.ActivityKind;
import com.jaeychoi.omnime.domain.admin.activity.ActivityRecord;
import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;

/**
 * 한 사람의 활동을 표 여럿에서 모아 새것부터 한 줄로 세운다. 줄마다 열쇠({@code <종류 글자>:<원본 id>})를 붙여 같은 시각의 줄도
 * 순서가 정해지고, 커서는 {@code (시각, 열쇠)} 하나로 다음 페이지를 연다.
 *
 * <p>사용자가 쓴 글(요청 글·일정 제목)은 읽지 않는다 — 전부 봉인된 칸이고, 운영자에게 보일 이유도 없다.
 */
final class JdbcActivityTimelineRepository implements ActivityTimelineRepository {

    private static final ProposalSql PROPOSAL = new ProposalSql("p");
    private static final RequestSql JOB = new RequestSql("j");

    private final NamedParameterJdbcTemplate jdbc;

    JdbcActivityTimelineRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public boolean userExists(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM users WHERE id = :userId AND deleted_at IS NULL)",
                new MapSqlParameterSource("userId", userId),
                Boolean.class));
    }

    @Override
    public List<ActivityRecord> findBefore(UUID userId, Optional<Position> before, int limit) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("limit", limit)
                .addValue("userSources", RequestSql.userSources());
        before.ifPresent(
                position -> parameters.addValue("beforeAt", ts(position.at())).addValue("beforeKey", position.key()));
        // 요청은 뿌리마다 다시 보내기까지 따라가야 하므로 커서보다 앞선 것만 뿌리로 삼는다.
        String rootBound = before.isPresent() ? " AND j.created_at <= :beforeAt" : "";
        String sql = "WITH RECURSIVE roots AS (SELECT j.id, j.user_id, j.created_at, "
                + JOB.method()
                + " AS source FROM interpretation_jobs j"
                + " WHERE j.user_id = :userId AND j.retried_from_job_id IS NULL"
                + rootBound
                + "), "
                + RequestSql.rootOutcomes()
                + ", activity AS ("
                + " SELECT r.created_at AS at, 'REQUEST' AS kind, 'q:' || r.id AS key, r.source AS subject,"
                + " o.outcome AS detail, o.proposals AS found, o.registered AS registered"
                + " FROM roots r JOIN root_outcomes o ON o.root_id = r.id"
                + " UNION ALL"
                + " SELECT " + PROPOSAL.resolvedAt() + ", 'REGISTRATION', 'p:' || p.id, p.type,"
                + " CASE WHEN " + PROPOSAL.edited() + " THEN 'edited' WHEN " + PROPOSAL.automatic()
                + " THEN 'automatic' ELSE 'tapped' END, 0, 0"
                + " FROM interpretations p WHERE p.user_id = :userId AND " + PROPOSAL.registered()
                + " UNION ALL"
                + " SELECT s.created_at, 'REGISTRATION', 's:' || s.id, 'MANUAL', 'manual', 0, 0"
                + " FROM schedules s WHERE s.user_id = :userId AND s.source = 'MANUAL'"
                + " UNION ALL"
                + " SELECT " + PROPOSAL.resolvedAt() + ", 'REJECTION', 'p:' || p.id, p.type, NULL, 0, 0"
                + " FROM interpretations p WHERE p.user_id = :userId AND " + PROPOSAL.rejected()
                + " UNION ALL"
                + " SELECT a.updated_at, 'SETTING', 'a:' || a.user_id, 'automation', a.default_mode, 0, 0"
                + " FROM automation_settings a WHERE a.user_id = :userId"
                + " UNION ALL"
                // CALENDAR-TABLES-LEGACY: 네이버 연결을 calendar_import_accounts에서 읽는다 — A2에서 새 캘린더 표로 옮기고 B에서
                // 지운다(calendar-tables-redesign-2026-10-26)
                + " SELECT c.connected_at, 'SETTING', 'c:' || c.id, 'calendar_import', c.provider_key, 0, 0"
                + " FROM calendar_import_accounts c WHERE c.user_id = :userId"
                + " UNION ALL"
                + " SELECT i.connected_at, 'SETTING', 'i:' || i.id, 'integration', i.provider_key, 0, 0"
                + " FROM integration_connections i WHERE i.user_id = :userId"
                + ")"
                + " SELECT at, kind, key, subject, detail, found, registered FROM activity"
                + (before.isPresent() ? " WHERE (at, key) < (:beforeAt, :beforeKey)" : "")
                + " ORDER BY at DESC, key DESC LIMIT :limit";
        return jdbc.query(
                sql,
                parameters,
                (rs, i) -> new ActivityRecord(
                        rs.getTimestamp("at").toInstant(),
                        ActivityKind.valueOf(rs.getString("kind")),
                        rs.getString("key"),
                        rs.getString("subject"),
                        rs.getString("detail"),
                        rs.getLong("found"),
                        rs.getLong("registered")));
    }
}
