package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.decide.PendingReporter;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 건의 받는 사람 — 신고 표와 문의 표에서 읽는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCaseRecipients implements CaseRecipients {

    private final NamedParameterJdbcTemplate jdbc;

    /** 사람마다 처리 대기 중인 가장 이른 신고 하나({@code DISTINCT ON}), 그 신고가 이른 차례로. */
    @Override
    public List<PendingReporter> pendingReporters(SupportCase.ReportTarget target) {
        return jdbc.query(
                """
                SELECT reporter_id, id FROM (
                    SELECT DISTINCT ON (reporter_id) reporter_id, id, created_at FROM reports
                     WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                     ORDER BY reporter_id, created_at, id
                ) first_reports
                 ORDER BY created_at, id
                """,
                params(target),
                (rs, rowNumber) ->
                        new PendingReporter(rs.getObject("reporter_id", UUID.class), rs.getObject("id", UUID.class)));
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
