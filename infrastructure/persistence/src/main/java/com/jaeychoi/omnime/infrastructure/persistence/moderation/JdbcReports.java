package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.report.Report;
import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportStatus;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.Reports;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 신고 표의 앱 쪽 — 넣고, 24시간 안의 같은 신고를 찾는다. 처리는 운영 콘솔의 어댑터가 한다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcReports implements Reports {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void add(Report report) {
        jdbc.update(
                """
                INSERT INTO reports
                    (id, reporter_id, target_type, target_id, subject_user_id, team_id, reason, status, created_at)
                VALUES (:id, :reporter, :type, :target, :subject, :team, :reason, :status, :at)
                """,
                new MapSqlParameterSource("id", report.id())
                        .addValue("reporter", report.reporterId())
                        .addValue("type", report.targetType().name())
                        .addValue("target", report.targetId())
                        .addValue("subject", report.subjectUserId())
                        .addValue("team", report.teamId())
                        .addValue("reason", report.reason().name())
                        .addValue("status", report.status().name())
                        .addValue("at", report.createdAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<Report> earliestSince(UUID reporterId, ReportTargetType type, UUID targetId, Instant since) {
        return jdbc
                .query(
                        """
                        SELECT * FROM reports
                         WHERE reporter_id = :reporter AND target_type = :type AND target_id = :target
                           AND status = 'PENDING' AND created_at >= :since
                         ORDER BY created_at, id
                         LIMIT 1
                        """,
                        new MapSqlParameterSource("reporter", reporterId)
                                .addValue("type", type.name())
                                .addValue("target", targetId)
                                .addValue("since", since.atOffset(ZoneOffset.UTC)),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    private static Report row(ResultSet rs) throws SQLException {
        return new Report(
                rs.getObject("id", UUID.class),
                rs.getObject("reporter_id", UUID.class),
                ReportTargetType.valueOf(rs.getString("target_type")),
                rs.getObject("target_id", UUID.class),
                rs.getObject("subject_user_id", UUID.class),
                rs.getObject("team_id", UUID.class),
                ReportReason.valueOf(rs.getString("reason")),
                ReportStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
