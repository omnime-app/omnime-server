package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 채널에 보일 건의 내용. 문의는 제목·본문·종류(연락처는 읽지 않는다), 신고는 기다리는 신고의 사유별 수와 사람 수뿐이다 — 신고된
 * 글은 콘솔에서 본다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCaseDetails implements CaseDetails {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<CaseDetails.Inquiry> inquiry(UUID inquiryId) {
        return jdbc
                .query(
                        "SELECT title, content, category, created_at FROM inquiries WHERE id = :id",
                        new MapSqlParameterSource("id", inquiryId),
                        (rs, i) -> new CaseDetails.Inquiry(
                                rs.getString("title"),
                                rs.getString("content"),
                                rs.getString("category"),
                                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<CaseDetails.Report> report(SupportCase.ReportTarget target) {
        MapSqlParameterSource params = new MapSqlParameterSource("type", target.type()).addValue("target", target.id());
        Map<String, Long> reasons = new LinkedHashMap<>();
        int[] reporters = {0};
        Instant[] first = {null};
        jdbc.query(
                """
                SELECT reason, count(*) AS n, count(DISTINCT reporter_id) AS people, min(created_at) AS first_at
                  FROM reports
                 WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                 GROUP BY reason
                 ORDER BY count(*) DESC, reason
                """,
                params,
                rs -> {
                    reasons.put(rs.getString("reason"), rs.getLong("n"));
                    Instant at = rs.getObject("first_at", OffsetDateTime.class).toInstant();
                    first[0] = first[0] == null || at.isBefore(first[0]) ? at : first[0];
                });
        if (reasons.isEmpty()) {
            return Optional.empty();
        }
        Integer people = jdbc.queryForObject(
                """
                SELECT count(DISTINCT reporter_id) FROM reports
                 WHERE target_type = :type AND target_id = :target AND status = 'PENDING'
                """,
                params,
                Integer.class);
        reporters[0] = people == null ? 0 : people;
        return Optional.of(new CaseDetails.Report(reasons, reporters[0], first[0]));
    }
}
