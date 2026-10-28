package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 건의 받는 사람 — 신고 표와 문의 표에서 읽는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCaseRecipients implements CaseRecipients {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<UUID> pendingReporters(SupportCase.ReportTarget target) {
        return jdbc.queryForList(
                """
                SELECT reporter_id FROM reports
                 WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                 GROUP BY reporter_id
                 ORDER BY min(created_at)
                """,
                params(target),
                UUID.class);
    }

    @Override
    public Optional<UUID> anyPendingReport(SupportCase.ReportTarget target) {
        return jdbc
                .queryForList(
                        """
                        SELECT id FROM reports
                         WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                         ORDER BY created_at, id
                         LIMIT 1
                        """,
                        params(target),
                        UUID.class)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<String> inquiryTitle(UUID inquiryId) {
        return jdbc
                .queryForList(
                        "SELECT title FROM inquiries WHERE id = :id",
                        new MapSqlParameterSource("id", inquiryId),
                        String.class)
                .stream()
                .findFirst();
    }

    private static MapSqlParameterSource params(SupportCase.ReportTarget target) {
        return new MapSqlParameterSource("type", target.type()).addValue("target", target.id());
    }
}
