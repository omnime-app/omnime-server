package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.report.AdminReportDetail;
import com.jaeychoi.omnime.domain.admin.report.AdminReportOriginal;
import com.jaeychoi.omnime.domain.admin.report.AdminReportPage;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.AdminReportSummary;
import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReportRef;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 신고. 대상의 글은 풀어서 길이만 남긴 가림("●●●●")으로 내고, 원문은 {@link #original}만 준다. 닫기는 처리 대기인 줄만 바꾸는
 * 조건부 UPDATE 한 문장이다 — 두 운영자가 같이 눌러도 한쪽만 닫는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminReportRepository implements AdminReportRepository {

    private static final int MASK_LENGTH = 8;
    private static final String SAME_TARGET = "x.target_type = r.target_type AND x.target_id = r.target_id";

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public AdminReportPage list(String status, Instant now, PageRequest page) {
        MapSqlParameterSource params = new MapSqlParameterSource("status", status)
                .addValue("limit", page.size())
                .addValue("offset", (long) page.page() * page.size());
        String where = status == null ? "" : " WHERE r.status = :status";
        String order =
                "PENDING".equals(status) ? " ORDER BY r.created_at, r.id" : " ORDER BY r.created_at DESC, r.id DESC";
        Long total = jdbc.queryForObject("SELECT count(*) FROM reports r" + where, params, Long.class);
        List<AdminReportSummary> rows = jdbc.query(
                "SELECT r.*,"
                        + " (SELECT count(*) FROM reports x WHERE " + SAME_TARGET
                        + " AND x.status = 'PENDING') AS pending,"
                        + " (SELECT count(*) FROM reports x WHERE " + SAME_TARGET + ") AS total"
                        + " FROM reports r" + where + order + " LIMIT :limit OFFSET :offset",
                params,
                (rs, i) -> {
                    Instant created = instant(rs, "created_at");
                    Instant resolved = instant(rs, "resolved_at");
                    String type = rs.getString("target_type");
                    UUID targetId = rs.getObject("target_id", UUID.class);
                    return new AdminReportSummary(
                            rs.getObject("id", UUID.class),
                            created,
                            type,
                            targetId,
                            masked(type, targetId),
                            rs.getString("reason"),
                            rs.getString("status"),
                            rs.getLong("pending"),
                            rs.getLong("total"),
                            Duration.between(created, resolved == null ? now : resolved)
                                    .toSeconds());
                });
        Map<String, Object> pending = jdbc.queryForMap(
                """
                SELECT count(*) AS reports, count(DISTINCT (target_type, target_id)) AS targets
                  FROM reports WHERE status = 'PENDING'
                """,
                new MapSqlParameterSource());
        return new AdminReportPage(
                rows,
                page.page(),
                page.size(),
                total == null ? 0 : total,
                ((Number) pending.get("reports")).longValue(),
                ((Number) pending.get("targets")).longValue());
    }

    @Override
    public Optional<AdminReportDetail> detail(UUID reportId) {
        return jdbc
                .query(
                        "SELECT r.*,"
                                + " (SELECT count(*) FROM reports x WHERE " + SAME_TARGET
                                + " AND x.status = 'PENDING') AS pending,"
                                + " (SELECT count(*) FROM reports x WHERE " + SAME_TARGET + ") AS total,"
                                + " (SELECT count(DISTINCT x.reporter_id) FROM reports x WHERE " + SAME_TARGET
                                + ") AS reporters,"
                                + " (SELECT u.created_at FROM users u WHERE u.id = r.subject_user_id"
                                + "   AND u.deleted_at IS NULL) AS subject_joined_at,"
                                + " (SELECT count(*) FROM team_members m JOIN teams mt ON mt.id = m.team_id AND mt.deleted_at IS NULL WHERE m.user_id = r.subject_user_id AND m.left_at IS NULL) AS subject_teams"
                                + " FROM reports r WHERE r.id = :id",
                        new MapSqlParameterSource("id", reportId),
                        (rs, i) -> {
                            String type = rs.getString("target_type");
                            UUID targetId = rs.getObject("target_id", UUID.class);
                            return new AdminReportDetail(
                                    rs.getObject("id", UUID.class),
                                    rs.getObject("reporter_id", UUID.class),
                                    type,
                                    targetId,
                                    masked(type, targetId),
                                    rs.getString("reason"),
                                    rs.getString("status"),
                                    instant(rs, "created_at"),
                                    rs.getObject("subject_user_id", UUID.class),
                                    instant(rs, "subject_joined_at"),
                                    rs.getInt("subject_teams"),
                                    rs.getObject("team_id", UUID.class),
                                    rs.getLong("pending"),
                                    rs.getLong("total"),
                                    reasonsOf(type, targetId),
                                    rs.getLong("reporters"),
                                    rs.getString("resolution"),
                                    rs.getObject("resolved_by", UUID.class),
                                    instant(rs, "resolved_at"));
                        })
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AdminReportOriginal> original(UUID reportId) {
        return find(reportId)
                .map(report -> new AdminReportOriginal(
                        report.id(),
                        report.targetType(),
                        report.targetId(),
                        fieldsOf(report.targetType(), report.targetId()),
                        "TEAM_SCHEDULE".equals(report.targetType()) && scheduleDeleted(report.targetId())));
    }

    /** 신고된 일정을 주인이 그 뒤에 지웠나. 원문은 지웠어도 보인다(증거) — 지운 일정을 읽는 이 저장소의 자리는 운영자 원문뿐이다. */
    private boolean scheduleDeleted(UUID scheduleId) {
        return Boolean.TRUE.equals(jdbc.query(
                "SELECT deleted_at IS NOT NULL FROM schedules WHERE id = :id",
                new MapSqlParameterSource("id", scheduleId),
                rs -> rs.next() && rs.getBoolean(1)));
    }

    @Override
    public Optional<ReportRef> find(UUID reportId) {
        return jdbc
                .query(
                        "SELECT * FROM reports WHERE id = :id",
                        new MapSqlParameterSource("id", reportId),
                        (rs, i) -> new ReportRef(
                                rs.getObject("id", UUID.class),
                                rs.getString("status"),
                                rs.getString("target_type"),
                                rs.getObject("target_id", UUID.class),
                                rs.getObject("subject_user_id", UUID.class),
                                rs.getObject("team_id", UUID.class),
                                rs.getString("reason")))
                .stream()
                .findFirst();
    }

    /**
     * 닫은 신고를 접수한 차례로 돌려준다({@code RETURNING}은 차례를 정하지 않는다). 신고한 사람마다 맨 앞의 것이 그 사람의 첫 신고다 — 알림의
     * 장부 키와 앱이 열 신고가 이것이다.
     */
    @Override
    public List<ClosedReport> closePending(
            String targetType, UUID targetId, ReportResolution resolution, UUID adminId, Instant at) {
        return jdbc.query(
                """
                WITH closed AS (
                    UPDATE reports SET status = :status, resolution = :resolution, resolved_by = :admin, resolved_at = :at
                     WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                    RETURNING id, reporter_id, created_at
                )
                SELECT id, reporter_id FROM closed ORDER BY created_at, id
                """,
                new MapSqlParameterSource("status", resolution.closedStatus())
                        .addValue("resolution", resolution.name())
                        .addValue("admin", adminId)
                        .addValue("at", at.atOffset(ZoneOffset.UTC))
                        .addValue("type", targetType)
                        .addValue("target", targetId),
                (rs, i) -> new ClosedReport(
                        rs.getObject("id", UUID.class), rs.getObject("reporter_id", UUID.class), resolution));
    }

    private Map<String, Long> reasonsOf(String type, UUID targetId) {
        Map<String, Long> reasons = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT reason, count(*) AS n FROM reports WHERE target_type = :type AND target_id = :target
                 GROUP BY reason ORDER BY n DESC, reason
                """,
                new MapSqlParameterSource("type", type).addValue("target", targetId),
                rs -> {
                    reasons.put(rs.getString("reason"), rs.getLong("n"));
                });
        return reasons;
    }

    /** 대상의 글 — 모임 이름·설명, 닉네임, 일정 제목·장소·메모, 조율 제목·장소·메모. 비어 있는 칸은 빠진다. */
    private Map<String, String> fieldsOf(String type, UUID targetId) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", targetId);
        Map<String, String> fields = new LinkedHashMap<>();
        switch (type) {
            case "TEAM" -> jdbc.query("SELECT name_enc, description_enc FROM teams WHERE id = :id", params, rs -> {
                put(fields, "name", rs.getBytes("name_enc"));
                put(fields, "description", rs.getBytes("description_enc"));
            });
            case "USER" -> jdbc.query("SELECT nickname FROM users WHERE id = :id", params, rs -> {
                String nickname = rs.getString("nickname");
                if (nickname != null) {
                    fields.put("nickname", nickname);
                }
            });
            case "TEAM_SCHEDULE" -> jdbc.query(
                    "SELECT title_enc, location_enc, description_enc FROM schedules WHERE id = :id", params, rs -> {
                        put(fields, "title", rs.getBytes("title_enc"));
                        put(fields, "location", rs.getBytes("location_enc"));
                        put(fields, "description", rs.getBytes("description_enc"));
                    });
            case "TIME_POLL" -> jdbc.query(
                    "SELECT title_enc, location_enc, notes_enc FROM team_time_polls WHERE id = :id", params, rs -> {
                        put(fields, "title", rs.getBytes("title_enc"));
                        put(fields, "location", rs.getBytes("location_enc"));
                        put(fields, "notes", rs.getBytes("notes_enc"));
                    });
            default -> {}
        }
        return fields;
    }

    private void put(Map<String, String> fields, String name, byte[] sealed) {
        if (sealed != null) {
            fields.put(name, cipher.open(sealed));
        }
    }

    /** 대상의 대표 글(이름·닉네임·제목)을 길이만큼(최대 8) 가린다. 대상이 사라졌으면 비어 있다. */
    private String masked(String type, UUID targetId) {
        Map<String, String> fields = fieldsOf(type, targetId);
        String primary = fields.getOrDefault("name", fields.getOrDefault("nickname", fields.get("title")));
        if (primary == null) {
            return null;
        }
        int length = Math.max(1, Math.min(MASK_LENGTH, primary.codePointCount(0, primary.length())));
        return "●".repeat(length);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
