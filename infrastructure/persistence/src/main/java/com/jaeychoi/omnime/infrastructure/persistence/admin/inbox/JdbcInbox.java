package com.jaeychoi.omnime.infrastructure.persistence.admin.inbox;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.inbox.InboxItem;
import com.jaeychoi.omnime.domain.admin.inbox.InboxQuery;
import com.jaeychoi.omnime.domain.admin.inbox.InboxRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 처리함 한 장. 열린 칸은 {@code idx_support_cases_inbox_open}, 닫힌 칸은 {@code idx_support_cases_inbox_closed}를 차례대로 읽는다 — 둘 다
 * {@code (created_at, id)}라 커서 조건과 차례가 색인과 같다. 상태 하나·종류로 거르는 것은 읽으며 거른다.
 *
 * <p>상태 조건은 글자로 박는다(값은 정해진 상태 이름뿐이다). 바인드 값으로는 준비된 문장의 일반 계획이 부분 색인의 조건을 증명하지 못한다.
 *
 * <p>줄마다 붙는 값은 모두 색인 하나로 찾는다 — 문의는 기본 키, 처리 대기 신고 수는 {@code idx_reports_pending_target}, 자동 답 뒤의 또 문의는
 * {@code idx_support_cases_owner_inquiries}. 한 장이 50줄까지라 줄마다 한 번씩이다.
 *
 * <p><b>글은 읽지 않는다</b>(문의 제목·본문, 판단 까닭, 초안). {@code SELECT}에 없으면 위쪽에서 흘릴 자리도 없다.
 */
@RequiredArgsConstructor
final class JdbcInbox implements InboxRepository {

    private static final Set<String> STATES =
            Set.of("TRIAGING", "AUTO_REPLIED", "AWAITING", "DECIDING", "INVESTIGATING", "CONFIRMED", "DISMISSED");

    private static final String CURSOR_SEPARATOR = "|";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public CursorPage<InboxItem> findPage(InboxQuery query) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("now", Timestamp.from(query.now()))
                .addValue("postingBefore", Timestamp.from(query.now().minus(query.postingGrace())))
                .addValue("followUpSeconds", query.autoReplyFollowUp().toSeconds())
                .addValue("limit", query.limit() + 1);
        StringBuilder where = new StringBuilder("c.state IN (")
                .append(literals(query.states()))
                .append(")");
        if (query.kind() != null) {
            where.append(" AND c.kind = :kind");
            parameters.addValue("kind", query.kind());
        }
        Cursor after = Cursor.decode(query.cursor());
        if (after != null) {
            where.append(
                    query.oldestFirst()
                            ? " AND (c.created_at, c.id) > (:at, :id)"
                            : " AND (c.created_at, c.id) < (:at, :id)");
            parameters.addValue("at", Timestamp.from(after.createdAt())).addValue("id", after.id());
        }
        String direction = query.oldestFirst() ? "ASC" : "DESC";

        List<InboxItem> rows = jdbc.query(
                """
                SELECT c.id, c.kind, c.state, c.topic, c.owner_id, c.inquiry_id, c.target_type, c.target_id, c.decision,
                       c.created_at, c.updated_at,
                       i.category AS inquiry_category, i.answered_via,
                       CASE WHEN c.state IN ('AUTO_REPLIED', 'CONFIRMED', 'DISMISSED')
                            THEN COALESCE(c.decided_at, i.answered_at, c.updated_at) END AS closed_at,
                       CASE WHEN c.kind = 'REPORT' THEN
                            (SELECT count(*) FROM reports r
                              WHERE r.target_type = c.target_type AND r.target_id = c.target_id AND r.status = 'PENDING')
                       END AS pending_reports,
                       CASE WHEN c.kind = 'REPORT' THEN
                            (SELECT r.id FROM reports r
                              WHERE r.target_type = c.target_type AND r.target_id = c.target_id AND r.status = 'PENDING'
                              ORDER BY r.created_at, r.id
                              LIMIT 1)
                       END AS report_id,
                       CASE WHEN c.ops_message_ref IS NOT NULL THEN 'POSTED'
                            WHEN c.ops_post_attempted_at IS NULL THEN 'NOT_ATTEMPTED'
                            WHEN c.ops_post_attempted_at >= :postingBefore THEN 'POSTING'
                            ELSE 'FAILED' END AS ops_post,
                       (c.state = 'AUTO_REPLIED' AND EXISTS (
                            SELECT 1 FROM support_cases f
                             WHERE f.kind = 'INQUIRY' AND f.owner_id = c.owner_id AND f.id <> c.id
                               AND f.created_at > COALESCE(i.answered_at, c.updated_at)
                               AND f.created_at <= COALESCE(i.answered_at, c.updated_at)
                                                    + make_interval(secs => :followUpSeconds))) AS auto_reply_needs_review
                  FROM support_cases c
                  LEFT JOIN inquiries i ON i.id = c.inquiry_id
                 WHERE %s
                 ORDER BY c.created_at %s, c.id %s
                 LIMIT :limit
                """
                        .formatted(where, direction, direction),
                parameters,
                (rs, i) -> item(rs));

        boolean hasNext = rows.size() > query.limit();
        List<InboxItem> content = hasNext ? rows.subList(0, query.limit()) : rows;
        return new CursorPage<>(content, hasNext ? Cursor.encode(content.getLast()) : null, hasNext);
    }

    private static InboxItem item(ResultSet rs) throws SQLException {
        Object pendingReports = rs.getObject("pending_reports");
        return new InboxItem(
                rs.getObject("id", UUID.class),
                rs.getString("kind"),
                rs.getString("state"),
                rs.getString("topic"),
                rs.getObject("owner_id", UUID.class),
                rs.getObject("inquiry_id", UUID.class),
                rs.getString("inquiry_category"),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class),
                pendingReports == null ? null : ((Number) pendingReports).intValue(),
                rs.getObject("report_id", UUID.class),
                rs.getString("answered_via"),
                rs.getString("decision"),
                InboxItem.OpsPost.valueOf(rs.getString("ops_post")),
                rs.getBoolean("auto_reply_needs_review"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                instant(rs, "closed_at"),
                0);
    }

    /** 정해진 상태 이름만 글자로 박는다. 다른 값이 오면 질의를 만들지 않는다. */
    private static String literals(List<String> states) {
        if (states.isEmpty() || !STATES.containsAll(states)) {
            throw new IllegalArgumentException("unknown support case states: " + states);
        }
        return states.stream().map(state -> "'" + state + "'").collect(Collectors.joining(", "));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** 만든 때와 id를 함께 싣는다. 겉으로 읽히지 않게 감싸 두지만 비밀은 아니다 — 정렬 위치일 뿐이다. */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(InboxItem last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.caseId();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        /** 읽을 수 없는 커서는 없는 것으로 본다. 첫 장이 나갈 뿐이라 오류로 세울 까닭이 없다(문의 목록과 같다). */
        static Cursor decode(String cursor) {
            if (cursor == null || cursor.isBlank()) {
                return null;
            }
            try {
                String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
                int separator = raw.lastIndexOf(CURSOR_SEPARATOR);
                if (separator <= 0) {
                    return null;
                }
                return new Cursor(
                        Instant.parse(raw.substring(0, separator)), UUID.fromString(raw.substring(separator + 1)));
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
    }
}
