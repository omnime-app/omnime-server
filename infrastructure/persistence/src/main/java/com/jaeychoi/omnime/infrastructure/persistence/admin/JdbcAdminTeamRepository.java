package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.team.AdminTeamDetail;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamOriginal;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamRepository;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamSummary;
import com.jaeychoi.omnime.domain.admin.team.HiddenTeam;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 모임. 앱 쪽 저장소와 달리 운영자가 숨긴 모임도 본다. 이름은 풀어서 길이만 남긴 가림("●●●●")으로 내고, 원문은 {@link #original}만
 * 준다. 숨기기·풀기는 숨김 칸이 비어 있을/차 있을 때만 쓰는 조건부 UPDATE 한 문장이다 — 두 운영자가 같이 눌러도 한 번만 일어난다.
 *
 * <p>지운 모임(지움 표시, {@code deleted_at})은 모든 조회·숨기기에서 없는 모임이다 — 재설계 전에는 행이 없었고, 이름도 비어 있다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminTeamRepository implements AdminTeamRepository {

    private static final Duration RECENT = Duration.ofDays(30);
    private static final int MASK_LENGTH = 8;

    /** 모임·그 일정·그 조율에 들어온 신고. */
    private static final String REPORTS =
            "(SELECT count(*) FROM reports r WHERE r.team_id = t.id OR (r.target_type = 'TEAM' AND r.target_id = t.id))";

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public PageResult<AdminTeamSummary> find(
            UUID teamId, UUID ownerId, boolean hiddenOnly, Instant now, PageRequest page) {
        // 지운 모임(지움 표시)은 전에는 행이 없었다 — 그대로 보이지 않게 뺀다(재설계 PR-D).
        String where = " WHERE t.deleted_at IS NULL"
                + (teamId == null ? "" : " AND t.id = :teamId")
                + (ownerId == null
                        ? ""
                        : " AND EXISTS (SELECT 1 FROM team_members o WHERE o.team_id = t.id AND o.user_id = :ownerId AND o.left_at IS NULL"
                                + " AND o.role = 'OWNER')")
                + (hiddenOnly ? " AND t.moderated_hidden_at IS NOT NULL" : "");
        MapSqlParameterSource params = new MapSqlParameterSource("teamId", teamId)
                .addValue("ownerId", ownerId)
                .addValue("recent", now.minus(RECENT).atOffset(ZoneOffset.UTC))
                .addValue("limit", page.size())
                .addValue("offset", (long) page.page() * page.size());
        Long total = jdbc.queryForObject("SELECT count(*) FROM teams t" + where, params, Long.class);
        List<AdminTeamSummary> rows = jdbc.query(
                """
                SELECT t.id, t.name_enc, t.status, t.created_at, t.moderated_hidden_at,
                       (SELECT m.user_id FROM team_members m WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL) AS owner_id,
                       (SELECT count(*) FROM team_members m WHERE m.team_id = t.id AND m.left_at IS NULL) AS member_count,
                       (SELECT count(*) FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id WHERE ts.team_id = t.id AND s.created_at >= :recent AND s.deleted_at IS NULL) AS recent,
                """
                        + REPORTS
                        + " AS report_count FROM teams t"
                        + where
                        + " ORDER BY t.created_at DESC, t.id DESC LIMIT :limit OFFSET :offset",
                params,
                (rs, i) -> new AdminTeamSummary(
                        rs.getObject("id", UUID.class),
                        masked(rs.getBytes("name_enc")),
                        rs.getObject("owner_id", UUID.class),
                        instant(rs, "created_at"),
                        rs.getInt("member_count"),
                        rs.getInt("recent"),
                        rs.getLong("report_count"),
                        rs.getString("status"),
                        rs.getObject("moderated_hidden_at") != null));
        return new PageResult<>(rows, page.page(), page.size(), total == null ? 0 : total);
    }

    @Override
    public Optional<AdminTeamDetail> detail(UUID teamId, Instant now) {
        return jdbc
                .query(
                        """
                        SELECT t.*,
                               (SELECT m.user_id FROM team_members m WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL) AS owner_id,
                               (SELECT count(*) FROM team_members m WHERE m.team_id = t.id AND m.left_at IS NULL) AS member_count,
                               (SELECT count(*) FROM team_join_requests j WHERE j.team_id = t.id AND j.status = 'PENDING')
                                   AS pending_requests,
                               (SELECT count(*) FROM team_schedules ts JOIN schedules s ON s.id = ts.schedule_id WHERE ts.team_id = t.id AND s.created_at >= :recent AND s.deleted_at IS NULL)
                                   AS recent,
                               (SELECT count(*) FROM team_time_polls p WHERE p.team_id = t.id AND p.status = 'DECIDED')
                                   AS polls_decided,
                               (SELECT count(*) FROM team_time_polls p WHERE p.team_id = t.id
                                   AND p.close_reason IS DISTINCT FROM 'REPLACED') AS polls_total,
                        """
                                + REPORTS
                                + """
                                 AS report_count,
                               (SELECT count(*) FROM reports r WHERE r.status = 'PENDING'
                                   AND (r.team_id = t.id OR (r.target_type = 'TEAM' AND r.target_id = t.id)))
                                   AS pending_report_count
                          FROM teams t WHERE t.id = :teamId AND t.deleted_at IS NULL
                        """,
                        new MapSqlParameterSource("teamId", teamId)
                                .addValue("recent", now.minus(RECENT).atOffset(ZoneOffset.UTC)),
                        (rs, i) -> new AdminTeamDetail(
                                rs.getObject("id", UUID.class),
                                masked(rs.getBytes("name_enc")),
                                rs.getBytes("description_enc") != null,
                                rs.getString("status"),
                                rs.getString("join_policy"),
                                instant(rs, "ends_at"),
                                rs.getString("end_policy"),
                                rs.getObject("owner_id", UUID.class),
                                rs.getInt("member_count"),
                                rs.getInt("pending_requests"),
                                rs.getInt("recent"),
                                rs.getInt("polls_decided"),
                                rs.getInt("polls_total"),
                                rs.getLong("report_count"),
                                rs.getLong("pending_report_count"),
                                instant(rs, "moderated_hidden_at"),
                                instant(rs, "created_at")))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AdminTeamOriginal> original(UUID teamId) {
        return jdbc
                .query(
                        "SELECT id, name_enc, description_enc FROM teams WHERE id = :teamId AND deleted_at IS NULL",
                        new MapSqlParameterSource("teamId", teamId),
                        (rs, i) -> {
                            byte[] description = rs.getBytes("description_enc");
                            return new AdminTeamOriginal(
                                    rs.getObject("id", UUID.class),
                                    cipher.open(rs.getBytes("name_enc")),
                                    description == null ? null : cipher.open(description));
                        })
                .stream()
                .findFirst();
    }

    @Override
    public Optional<HiddenTeam> hide(UUID teamId, Instant at) {
        return moderated(
                "UPDATE teams SET moderated_hidden_at = :at WHERE id = :teamId AND deleted_at IS NULL"
                        + " AND moderated_hidden_at IS NULL"
                        + " RETURNING id, name_enc, status",
                teamId,
                at);
    }

    @Override
    public Optional<HiddenTeam> unhide(UUID teamId, Instant at) {
        return moderated(
                "UPDATE teams SET moderated_hidden_at = NULL WHERE id = :teamId AND deleted_at IS NULL"
                        + " AND moderated_hidden_at IS NOT NULL"
                        + " RETURNING id, name_enc, status",
                teamId,
                at);
    }

    @Override
    public boolean exists(UUID teamId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM teams WHERE id = :teamId AND deleted_at IS NULL)",
                new MapSqlParameterSource("teamId", teamId),
                Boolean.class));
    }

    private Optional<HiddenTeam> moderated(String sql, UUID teamId, Instant at) {
        return jdbc
                .query(
                        sql,
                        new MapSqlParameterSource("teamId", teamId).addValue("at", at.atOffset(ZoneOffset.UTC)),
                        (rs, i) -> rs.getBytes("name_enc"))
                .stream()
                .findFirst()
                .map(name -> new HiddenTeam(
                        teamId, ownerOf(teamId), cipher.open(name), "PENDING_DELETE".equals(statusOf(teamId)), at));
    }

    private UUID ownerOf(UUID teamId) {
        return jdbc
                .queryForList(
                        "SELECT user_id FROM team_members WHERE team_id = :teamId AND role = 'OWNER' AND left_at IS NULL",
                        new MapSqlParameterSource("teamId", teamId),
                        UUID.class)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private String statusOf(UUID teamId) {
        return jdbc.queryForObject(
                "SELECT status FROM teams WHERE id = :teamId",
                new MapSqlParameterSource("teamId", teamId),
                String.class);
    }

    /** 이름의 글자 수만큼(최대 8) 가린다 — 원문을 풀어야 길이를 알 수 있다. */
    private String masked(byte[] sealedName) {
        String name = sealedName == null ? "" : cipher.open(sealedName);
        int length = Math.max(1, Math.min(MASK_LENGTH, name.codePointCount(0, name.length())));
        return "●".repeat(length);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
