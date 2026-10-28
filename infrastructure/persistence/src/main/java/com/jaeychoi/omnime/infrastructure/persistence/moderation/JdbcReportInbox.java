package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportDetail;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportStatus;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportSummary;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportInbox;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportNote;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 내 신고 읽기(문의·신고함). 문의함({@code JdbcInquiryInbox})과 같은 모양이다.
 *
 * <p><b>대상 id, 책임자, 모임, 처리 상태의 갈래(조치함·문제 없음), 조치, 처리한 운영자는 {@code SELECT}에 없다.</b> 상태는 질의 안에서
 * "처리했나" 하나로 줄여 읽는다 — 감추는 것이 응답 조립이 아니라 질의 자체라 위쪽에서 흘릴 자리가 없다. 건의 판단 까닭({@code ops_reason})과
 * 안내를 보낸 관리자도 읽지 않는다.
 *
 * <p>모든 질의가 {@code reporter_id = :reporter}를 건다. 남의 신고는 없는 것과 같다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcReportInbox implements ReportInbox {

    private static final String CURSOR_SEPARATOR = "|";

    /**
     * 신고 {@code r}의 중간 안내 — 같은 대상의 신고 건에 남은 안내 가운데 이 신고를 접수한 뒤부터 처리할 때까지 온 것. 안내 알림이 간 사람(그때
     * 처리를 기다리던 신고자)과 같은 범위다. {@code idx_support_cases_report_target}과 {@code idx_support_progress_notes_case}를 탄다.
     */
    private static final String NOTES_OF_REPORT =
            """
             FROM support_cases c
             JOIN support_progress_notes n ON n.case_id = c.id
            WHERE c.kind = 'REPORT' AND c.target_type = r.target_type AND c.target_id = r.target_id
              AND n.created_at >= r.created_at
              AND (r.resolved_at IS NULL OR n.created_at <= r.resolved_at)
            """;

    /** 읽지 않음 — 처리한 때와 마지막 중간 안내 가운데 늦은 쪽이 마지막으로 연 때보다 뒤다. 말이 없으면 거짓이다. */
    private static final String UNREAD = "COALESCE(GREATEST(r.resolved_at, (SELECT max(n.created_at)"
            + NOTES_OF_REPORT
            + ")) > COALESCE(r.seen_at, '-infinity'::timestamptz), false)";

    /** 목록과 상세가 같이 읽는 칸. 상태는 "처리했나"로만 읽는다. */
    private static final String COLUMNS =
            "r.id, r.target_type, r.reason, r.status <> 'PENDING' AS answered," + " r.created_at, r.resolved_at";

    private final NamedParameterJdbcTemplate jdbc;

    /** 한 건 더 읽어서 다음 페이지가 있는지 본다. 정렬과 커서가 {@code idx_reports_reporter_created}를 탄다. */
    @Override
    public CursorPage<MyReportSummary> findPage(UUID reporterId, String cursor, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("reporter", reporterId).addValue("limit", limit + 1);
        String after = "";
        Cursor decoded = Cursor.decode(cursor);
        if (decoded != null) {
            after = " AND (r.created_at, r.id) < (:afterAt, :afterId)";
            params.addValue("afterAt", decoded.createdAt().atOffset(ZoneOffset.UTC))
                    .addValue("afterId", decoded.id());
        }

        List<MyReportSummary> rows = jdbc.query(
                "SELECT " + COLUMNS + ", " + UNREAD + " AS unread FROM reports r WHERE r.reporter_id = :reporter"
                        + after
                        + " ORDER BY r.created_at DESC, r.id DESC LIMIT :limit",
                params,
                (rs, rowNumber) -> new MyReportSummary(
                        rs.getObject("id", UUID.class),
                        ReportTargetType.valueOf(rs.getString("target_type")),
                        ReportReason.valueOf(rs.getString("reason")),
                        status(rs),
                        instant(rs, "created_at"),
                        instant(rs, "resolved_at"),
                        rs.getBoolean("unread")));

        boolean hasNext = rows.size() > limit;
        List<MyReportSummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast()) : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }

    @Override
    public Optional<MyReportDetail> findOwn(UUID reporterId, UUID reportId) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", reportId).addValue("reporter", reporterId);
        List<MyReportDetail> found = jdbc.query(
                "SELECT " + COLUMNS + ", m.body AS answer"
                        + " FROM reports r LEFT JOIN reporter_messages m ON m.report_id = r.id"
                        + " WHERE r.id = :id AND r.reporter_id = :reporter",
                params,
                (rs, rowNumber) -> new MyReportDetail(
                        rs.getObject("id", UUID.class),
                        ReportTargetType.valueOf(rs.getString("target_type")),
                        ReportReason.valueOf(rs.getString("reason")),
                        status(rs),
                        instant(rs, "created_at"),
                        instant(rs, "resolved_at"),
                        List.of(),
                        rs.getString("answer")));
        return found.stream().findFirst().map(report -> withNotes(report, params));
    }

    /** 주인 조건을 안내 질의에도 한 번 더 건다. */
    private MyReportDetail withNotes(MyReportDetail report, MapSqlParameterSource params) {
        List<ReportNote> notes = jdbc.query(
                "SELECT note.body, note.created_at FROM reports r CROSS JOIN LATERAL (SELECT n.id, n.body, n.created_at"
                        + NOTES_OF_REPORT
                        + ") note WHERE r.id = :id AND r.reporter_id = :reporter"
                        + " ORDER BY note.created_at, note.id",
                params,
                (rs, rowNumber) -> new ReportNote(rs.getString("body"), instant(rs, "created_at")));
        return new MyReportDetail(
                report.id(),
                report.targetType(),
                report.reason(),
                report.status(),
                report.createdAt(),
                report.answeredAt(),
                notes,
                report.answer());
    }

    /** 연 때마다 적는다. 두 기기에서 엇갈려 들어와도 더 늦은 때가 남는다. */
    @Override
    public void markSeen(UUID reporterId, UUID reportId, Instant seenAt) {
        jdbc.update(
                "UPDATE reports SET seen_at = GREATEST(seen_at, :at) WHERE id = :id AND reporter_id = :reporter",
                new MapSqlParameterSource("id", reportId)
                        .addValue("reporter", reporterId)
                        .addValue("at", seenAt.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public long countUnread(UUID reporterId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM reports r WHERE r.reporter_id = :reporter AND " + UNREAD,
                new MapSqlParameterSource("reporter", reporterId),
                Long.class);
        return count == null ? 0 : count;
    }

    private static MyReportStatus status(ResultSet rs) throws SQLException {
        return rs.getBoolean("answered") ? MyReportStatus.ANSWERED : MyReportStatus.RECEIVED;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    /** 접수 시각과 id를 함께 싣는다. 겉으로 읽히지 않게 감싸 두지만 비밀은 아니다 — 정렬 위치일 뿐이다. */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(MyReportSummary last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.id();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        /** 읽을 수 없는 커서는 <b>없는 것으로 본다.</b> 첫 페이지가 나갈 뿐이다. */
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
