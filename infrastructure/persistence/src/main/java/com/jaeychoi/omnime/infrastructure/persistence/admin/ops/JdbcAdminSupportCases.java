package com.jaeychoi.omnime.infrastructure.persistence.admin.ops;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCase;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCaseRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 건을 콘솔 모양으로 읽는다 — 건 한 줄, 중간 안내, 조사 결과. 조사 결과의 글(JSONB)은 {@code JdbcSupportCases}가 적은 모양
 * ({@code findings}·{@code gaps}·{@code evidence}·{@code dropped})을 그대로 옮긴다. 근거의 시각은 저장하지 않으므로 없다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminSupportCases implements AdminSupportCaseRepository {

    private static final String CASE_COLUMNS =
            """
            c.id, c.kind, c.inquiry_id, c.target_type, c.target_id, c.state, c.topic, c.ops_reason,
            c.proposal_kind, c.proposal_action, c.proposal_suspend_days, c.reply_on_confirm, c.reply_on_dismiss,
            c.decision, c.decided_by, c.decided_at, c.created_at, c.updated_at, d.email AS decided_by_email
            """;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<AdminSupportCase> forInquiry(UUID inquiryId) {
        return one(
                "SELECT " + CASE_COLUMNS
                        + " FROM support_cases c LEFT JOIN admins d ON d.id = c.decided_by"
                        + " WHERE c.inquiry_id = :owner",
                inquiryId);
    }

    /**
     * 처리 대기면 열린 건, 처리했으면 신고가 기다리던 동안 살아 있던 닫힌 건 가운데 닫힌 때가 처리한 때에 가장 가까운 것. 까닭은
     * {@link AdminSupportCaseRepository#forReport}에. {@code idx_support_cases_report_target}을 탄다.
     */
    @Override
    public Optional<AdminSupportCase> forReport(UUID reportId) {
        return one(
                "SELECT " + CASE_COLUMNS
                        + """
                          FROM reports r
                          JOIN support_cases c
                            ON c.kind = 'REPORT' AND c.target_type = r.target_type AND c.target_id = r.target_id
                          LEFT JOIN admins d ON d.id = c.decided_by
                         WHERE r.id = :owner
                           AND ((r.status = 'PENDING' AND c.state IN ('TRIAGING', 'AWAITING', 'DECIDING', 'INVESTIGATING'))
                             OR (r.status <> 'PENDING' AND c.state IN ('AUTO_REPLIED', 'CONFIRMED', 'DISMISSED')
                                 AND c.created_at <= r.resolved_at
                                 AND COALESCE(c.decided_at, c.updated_at) >= r.created_at))
                         ORDER BY abs(extract(EPOCH FROM COALESCE(c.decided_at, c.updated_at) - COALESCE(r.resolved_at, c.updated_at))),
                                  c.updated_at DESC
                         LIMIT 1
                        """,
                reportId);
    }

    private Optional<AdminSupportCase> one(String sql, UUID owner) {
        List<AdminSupportCase> found =
                jdbc.query(sql, new MapSqlParameterSource("owner", owner), (rs, i) -> withoutChildren(rs));
        return found.stream().findFirst().map(this::withChildren);
    }

    private AdminSupportCase withChildren(AdminSupportCase base) {
        MapSqlParameterSource params = new MapSqlParameterSource("case", base.id());
        List<AdminSupportCase.ProgressNote> notes = jdbc.query(
                """
                SELECT n.body, n.sent_by, a.email, n.created_at
                  FROM support_progress_notes n LEFT JOIN admins a ON a.id = n.sent_by
                 WHERE n.case_id = :case
                 ORDER BY n.created_at, n.id
                """,
                params,
                (rs, i) -> new AdminSupportCase.ProgressNote(
                        rs.getString("body"),
                        rs.getObject("sent_by", UUID.class),
                        rs.getString("email"),
                        instant(rs, "created_at")));
        List<AdminSupportCase.Investigation> investigations = jdbc.query(
                """
                SELECT outcome, guidance, result::text AS result, created_at
                  FROM support_investigations
                 WHERE case_id = :case
                 ORDER BY created_at, id
                """,
                params,
                (rs, i) -> investigation(rs));
        return new AdminSupportCase(
                base.id(),
                base.kind(),
                base.inquiryId(),
                base.targetType(),
                base.targetId(),
                base.state(),
                base.topic(),
                base.opsReason(),
                base.proposal(),
                base.replyOnConfirm(),
                base.replyOnDismiss(),
                notes,
                base.decision(),
                investigations,
                base.createdAt(),
                base.updatedAt());
    }

    private static AdminSupportCase withoutChildren(ResultSet rs) throws SQLException {
        String proposalKind = rs.getString("proposal_kind");
        Integer suspendDays = rs.getObject("proposal_suspend_days", Integer.class);
        String decision = rs.getString("decision");
        return new AdminSupportCase(
                rs.getObject("id", UUID.class),
                rs.getString("kind"),
                rs.getObject("inquiry_id", UUID.class),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class),
                rs.getString("state"),
                rs.getString("topic"),
                rs.getString("ops_reason"),
                proposalKind == null
                        ? null
                        : new AdminSupportCase.Proposal(proposalKind, rs.getString("proposal_action"), suspendDays),
                rs.getString("reply_on_confirm"),
                rs.getString("reply_on_dismiss"),
                List.of(),
                decision == null
                        ? null
                        : new AdminSupportCase.Decision(
                                decision,
                                rs.getObject("decided_by", UUID.class),
                                rs.getString("decided_by_email"),
                                instant(rs, "decided_at")),
                List.of(),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static AdminSupportCase.Investigation investigation(ResultSet rs) throws SQLException {
        JsonNode result;
        try {
            result = JSON.readTree(rs.getString("result"));
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("support_investigations.result is not JSON", unreadable);
        }
        List<AdminSupportCase.Finding> findings = new ArrayList<>();
        for (JsonNode finding : result.path("findings")) {
            findings.add(new AdminSupportCase.Finding(
                    texts(finding.path("evidenceIds")),
                    finding.path("statement").asText("")));
        }
        List<AdminSupportCase.Evidence> evidence = new ArrayList<>();
        for (JsonNode piece : result.path("evidence")) {
            evidence.add(new AdminSupportCase.Evidence(
                    piece.path("id").asText(""),
                    piece.path("source").asText(""),
                    piece.path("text").asText("")));
        }
        return new AdminSupportCase.Investigation(
                rs.getString("outcome"),
                rs.getString("guidance"),
                findings,
                texts(result.path("gaps")),
                evidence,
                result.path("dropped").asInt(0),
                instant(rs, "created_at"));
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode value : array) {
            values.add(value.asText(""));
        }
        return values;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
