package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 건 표. 상태를 바꾸는 쓰기는 전부 {@code WHERE state = … AND version = …}가 붙은 한 문장이고, 바뀐 줄 수로 이겼는지 안다.
 * 중간 안내는 셈 올리기와 줄 넣기를 한 문장(CTE)으로 해서 상한을 넘을 틈이 없다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcSupportCases implements SupportCases {

    private static final String OPEN_STATES = "('TRIAGING', 'AWAITING', 'DECIDING', 'INVESTIGATING')";

    /** 조사 결과를 적을 때만 쓴다 — 글·목록뿐이라 모듈이 필요 없다. */
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<SupportCase> find(UUID id) {
        return jdbc
                .query(
                        "SELECT * FROM support_cases WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public boolean open(SupportCase supportCase) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", supportCase.id())
                .addValue("kind", supportCase.kind().name())
                .addValue("inquiry", supportCase.inquiryId().orElse(null))
                .addValue(
                        "targetType",
                        supportCase.target().map(SupportCase.ReportTarget::type).orElse(null))
                .addValue(
                        "targetId",
                        supportCase.target().map(SupportCase.ReportTarget::id).orElse(null))
                .addValue("owner", supportCase.ownerId())
                .addValue("state", supportCase.state().name())
                .addValue("topic", supportCase.topic().name())
                .addValue("at", supportCase.createdAt().atOffset(ZoneOffset.UTC));
        try {
            jdbc.update(
                    """
                    INSERT INTO support_cases
                        (id, kind, inquiry_id, target_type, target_id, owner_id, state, version, topic, created_at, updated_at)
                    VALUES (:id, :kind, :inquiry, :targetType, :targetId, :owner, :state, 0, :topic, :at, :at)
                    """,
                    params);
            return true;
        } catch (DuplicateKeyException alreadyOpen) {
            return false;
        }
    }

    @Override
    public Optional<SupportCase> findOpenReport(SupportCase.ReportTarget target) {
        return jdbc
                .query(
                        "SELECT * FROM support_cases WHERE kind = 'REPORT' AND target_type = :type AND target_id = :target"
                                + " AND state IN " + OPEN_STATES,
                        new MapSqlParameterSource("type", target.type()).addValue("target", target.id()),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public int inquiriesOpenedSince(UUID ownerId, Instant since) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM support_cases WHERE kind = 'INQUIRY' AND owner_id = :owner AND created_at >= :since",
                new MapSqlParameterSource("owner", ownerId).addValue("since", since.atOffset(ZoneOffset.UTC)),
                Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<SupportCase> claimUnposted(int limit, Instant at) {
        return jdbc.query(
                """
                UPDATE support_cases SET ops_post_attempted_at = :at
                 WHERE id IN (
                       SELECT id FROM support_cases
                        WHERE state IN ('AWAITING', 'AUTO_REPLIED') AND ops_post_attempted_at IS NULL
                        ORDER BY created_at
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED)
                RETURNING *
                """,
                new MapSqlParameterSource("at", at.atOffset(ZoneOffset.UTC)).addValue("limit", limit),
                (rs, i) -> row(rs));
    }

    @Override
    public void recordOpsMessage(UUID caseId, String messageRef) {
        jdbc.update(
                "UPDATE support_cases SET ops_message_ref = :ref WHERE id = :id AND ops_post_attempted_at IS NOT NULL",
                new MapSqlParameterSource("id", caseId).addValue("ref", messageRef));
    }

    @Override
    public Optional<String> opsMessage(UUID caseId) {
        return jdbc
                .queryForList(
                        "SELECT ops_message_ref FROM support_cases WHERE id = :id AND ops_message_ref IS NOT NULL",
                        new MapSqlParameterSource("id", caseId),
                        String.class)
                .stream()
                .findFirst();
    }

    @Override
    public List<SupportCase> claimForTriage(int limit, Instant at, Instant staleBefore) {
        return jdbc.query(
                """
                UPDATE support_cases SET triage_started_at = :at, triage_attempts = triage_attempts + 1
                 WHERE id IN (
                       SELECT id FROM support_cases
                        WHERE state = 'TRIAGING' AND (triage_started_at IS NULL OR triage_started_at < :stale)
                        ORDER BY created_at
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED)
                RETURNING *
                """,
                new MapSqlParameterSource("at", at.atOffset(ZoneOffset.UTC))
                        .addValue("stale", staleBefore.atOffset(ZoneOffset.UTC))
                        .addValue("limit", limit),
                (rs, i) -> row(rs));
    }

    @Override
    public int triageAttempts(UUID caseId) {
        Integer attempts = jdbc.queryForObject(
                "SELECT triage_attempts FROM support_cases WHERE id = :id",
                new MapSqlParameterSource("id", caseId),
                Integer.class);
        return attempts == null ? 0 : attempts;
    }

    @Override
    public boolean completeTriage(
            UUID caseId,
            CaseState to,
            CaseTopic topic,
            Optional<String> opsReason,
            Optional<CaseProposal> proposal,
            Optional<String> replyOnConfirm,
            Optional<String> replyOnDismiss,
            Instant at) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", caseId)
                .addValue("to", to.name())
                .addValue("topic", topic.name())
                .addValue("reason", opsReason.orElse(null))
                .addValue(
                        "kind",
                        proposal.map(p -> p instanceof CaseProposal.SendReply ? "SEND_REPLY" : "RESOLVE")
                                .orElse(null))
                .addValue(
                        "action",
                        proposal.filter(CaseProposal.Resolve.class::isInstance)
                                .map(p -> ((CaseProposal.Resolve) p).action().name())
                                .orElse(null))
                .addValue(
                        "days",
                        proposal.filter(CaseProposal.Resolve.class::isInstance)
                                .flatMap(p -> ((CaseProposal.Resolve) p).suspendDays())
                                .orElse(null))
                .addValue("confirm", replyOnConfirm.orElse(null))
                .addValue("dismiss", replyOnDismiss.orElse(null))
                .addValue("at", at.atOffset(ZoneOffset.UTC));
        return jdbc.update(
                        """
                        UPDATE support_cases
                           SET state = :to, topic = :topic, ops_reason = :reason,
                               proposal_kind = :kind, proposal_action = :action, proposal_suspend_days = :days,
                               reply_on_confirm = :confirm, reply_on_dismiss = :dismiss,
                               version = version + 1, updated_at = :at
                         WHERE id = :id AND state = 'TRIAGING'
                        """,
                        params)
                == 1;
    }

    @Override
    public List<SupportCase> claimForInvestigation(int limit, Instant at, Instant staleBefore) {
        return jdbc.query(
                """
                UPDATE support_cases SET investigation_started_at = :at
                 WHERE id IN (
                       SELECT id FROM support_cases
                        WHERE state = 'INVESTIGATING' AND (investigation_started_at IS NULL OR investigation_started_at < :stale)
                        ORDER BY updated_at
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED)
                RETURNING *
                """,
                new MapSqlParameterSource("at", at.atOffset(ZoneOffset.UTC))
                        .addValue("stale", staleBefore.atOffset(ZoneOffset.UTC))
                        .addValue("limit", limit),
                (rs, i) -> row(rs));
    }

    @Override
    public void recordInvestigation(
            UUID caseId, com.jaeychoi.omnime.domain.support.investigate.Investigation result, Instant at) {
        String body;
        try {
            body = JSON.writeValueAsString(java.util.Map.of(
                    "findings", result.findings(),
                    "gaps", result.gaps(),
                    "evidence",
                            result.evidence().stream()
                                    .map(e -> java.util.Map.of("id", e.id(), "source", e.source(), "text", e.text()))
                                    .toList(),
                    "dropped", result.droppedUnsupported()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
        jdbc.update(
                """
                INSERT INTO support_investigations (id, case_id, outcome, guidance, result, created_at)
                VALUES (:id, :case, :outcome, :guidance, CAST(:result AS jsonb), :at)
                """,
                new MapSqlParameterSource("id", UuidV7.generate(at))
                        .addValue("case", caseId)
                        .addValue("outcome", result.outcome().name())
                        .addValue("guidance", result.guidance().name())
                        .addValue("result", body)
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public boolean finishInvestigation(UUID caseId, Optional<String> replyOnConfirm, Instant at) {
        return jdbc.update(
                        """
                        UPDATE support_cases
                           SET state = 'AWAITING', version = version + 1, updated_at = :at, investigation_started_at = NULL,
                               reply_on_confirm = COALESCE(:confirm, reply_on_confirm),
                               proposal_kind = CASE WHEN kind = 'INQUIRY' AND COALESCE(:confirm, reply_on_confirm) IS NOT NULL
                                                    THEN 'SEND_REPLY' ELSE proposal_kind END
                         WHERE id = :id AND state = 'INVESTIGATING'
                        """,
                        new MapSqlParameterSource("id", caseId)
                                .addValue("confirm", replyOnConfirm.orElse(null))
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public int autoRepliesSince(UUID ownerId, Instant since) {
        Integer count = jdbc.queryForObject(
                """
                SELECT count(*) FROM support_cases
                 WHERE owner_id = :owner AND state = 'AUTO_REPLIED' AND updated_at >= :since
                """,
                new MapSqlParameterSource("owner", ownerId).addValue("since", since.atOffset(ZoneOffset.UTC)),
                Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public boolean closeForAnsweredInquiry(UUID inquiryId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE support_cases c
                           SET state = 'CONFIRMED', decision = 'REPLY', decided_by = i.answered_by, decided_at = :at,
                               version = c.version + 1, updated_at = :at
                          FROM inquiries i
                         WHERE c.inquiry_id = :inquiry AND i.id = c.inquiry_id AND i.answered_by IS NOT NULL
                           AND c.state IN ('TRIAGING', 'AWAITING', 'INVESTIGATING')
                        """,
                        new MapSqlParameterSource("inquiry", inquiryId).addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public boolean closeForResolvedReport(UUID reportId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE support_cases c
                           SET state = CASE WHEN r.resolution = 'NONE' THEN 'DISMISSED' ELSE 'CONFIRMED' END,
                               decision = CASE WHEN r.resolution = 'NONE' THEN 'DISMISS' ELSE 'CONFIRM' END,
                               decided_by = r.resolved_by, decided_at = :at, version = c.version + 1, updated_at = :at
                          FROM reports r
                         WHERE r.id = :report AND r.resolved_by IS NOT NULL
                           AND c.kind = 'REPORT' AND c.target_type = r.target_type AND c.target_id = r.target_id
                           AND c.state IN ('TRIAGING', 'AWAITING', 'INVESTIGATING')
                        """,
                        new MapSqlParameterSource("report", reportId).addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public boolean transition(UUID id, CaseState from, int expectedVersion, CaseState to) {
        return jdbc.update(
                        """
                        UPDATE support_cases SET state = :to, version = version + 1, updated_at = now()
                         WHERE id = :id AND state = :from AND version = :version
                        """,
                        new MapSqlParameterSource("id", id)
                                .addValue("from", from.name())
                                .addValue("to", to.name())
                                .addValue("version", expectedVersion))
                == 1;
    }

    @Override
    public boolean close(UUID id, CaseState to, CaseDecision decision, UUID operatorId, Instant at) {
        if (!to.closed()) {
            throw new IllegalArgumentException("close needs a closed state: " + to);
        }
        return jdbc.update(
                        """
                        UPDATE support_cases
                           SET state = :to, decision = :decision, decided_by = :operator, decided_at = :at, updated_at = :at
                         WHERE id = :id AND state = 'DECIDING'
                        """,
                        new MapSqlParameterSource("id", id)
                                .addValue("to", to.name())
                                .addValue("decision", decision.name())
                                .addValue("operator", operatorId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public boolean revertToAwaiting(UUID id) {
        return jdbc.update(
                        """
                        UPDATE support_cases SET state = 'AWAITING', version = version - 1, updated_at = now()
                         WHERE id = :id AND state = 'DECIDING'
                        """,
                        new MapSqlParameterSource("id", id))
                == 1;
    }

    @Override
    public boolean recordProgressNote(UUID caseId, String body, UUID operatorId, Instant at, int max) {
        return jdbc.update(
                        """
                        WITH bumped AS (
                            UPDATE support_cases SET progress_notes = progress_notes + 1, updated_at = :at
                             WHERE id = :id AND state IN ('AWAITING', 'INVESTIGATING') AND progress_notes < :max
                            RETURNING id
                        )
                        INSERT INTO support_progress_notes (id, case_id, body, sent_by, created_at)
                        SELECT :note, id, :body, :operator, :at FROM bumped
                        """,
                        new MapSqlParameterSource("id", caseId)
                                .addValue("note", UuidV7.generate(at))
                                .addValue("body", body)
                                .addValue("operator", operatorId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC))
                                .addValue("max", max))
                == 1;
    }

    private static SupportCase row(ResultSet rs) throws SQLException {
        String targetType = rs.getString("target_type");
        return new SupportCase(
                rs.getObject("id", UUID.class),
                CaseKind.valueOf(rs.getString("kind")),
                Optional.ofNullable(rs.getObject("inquiry_id", UUID.class)),
                targetType == null
                        ? Optional.empty()
                        : Optional.of(new SupportCase.ReportTarget(targetType, rs.getObject("target_id", UUID.class))),
                rs.getObject("owner_id", UUID.class),
                CaseState.valueOf(rs.getString("state")),
                rs.getInt("version"),
                CaseTopic.parse(rs.getString("topic")),
                Optional.ofNullable(rs.getString("ops_reason")),
                proposal(rs),
                Optional.ofNullable(rs.getString("reply_on_confirm")),
                Optional.ofNullable(rs.getString("reply_on_dismiss")),
                rs.getInt("progress_notes"),
                Optional.ofNullable(rs.getObject("decided_by", UUID.class)),
                Optional.ofNullable(rs.getString("decision")).map(CaseDecision::valueOf),
                Optional.ofNullable(rs.getObject("decided_at", OffsetDateTime.class))
                        .map(OffsetDateTime::toInstant),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private static Optional<CaseProposal> proposal(ResultSet rs) throws SQLException {
        String kind = rs.getString("proposal_kind");
        if (kind == null) {
            return Optional.empty();
        }
        if ("SEND_REPLY".equals(kind)) {
            return Optional.of(new CaseProposal.SendReply());
        }
        int days = rs.getInt("proposal_suspend_days");
        Optional<Integer> suspendDays = rs.wasNull() ? Optional.empty() : Optional.of(days);
        return Optional.of(
                new CaseProposal.Resolve(ReportAction.valueOf(rs.getString("proposal_action")), suspendDays));
    }
}
