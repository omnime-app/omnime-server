package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryDetail;
import com.jaeychoi.omnime.domain.inquiry.InquiryInbox;
import com.jaeychoi.omnime.domain.inquiry.InquiryNote;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.domain.inquiry.InquirySummary;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 문의함 읽기. 접수 어댑터({@link JpaInquiryRepository})와 달리 {@link JdbcTemplate}이다 — 돌아오는 것이 애그리거트가 아니라 화면 모양이고,
 * 쓰기는 읽음 칸 하나뿐이다.
 *
 * <p><b>답한 사람과 연락처는 {@code SELECT}에 없다.</b> 감추는 것이 응답 조립이 아니라 질의 자체라 위쪽에서 흘릴 자리가 없다.
 *
 * <p>모든 질의가 {@code user_id = ?}를 건다. 남의 문의는 없는 것과 같다. 중간 안내도 내 문의에 매인 건의 것만 읽는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcInquiryInbox implements InquiryInbox {

    private static final String CURSOR_SEPARATOR = "|";

    /**
     * 읽지 않음 — 운영자가 마지막으로 말한 때(답한 때 또는 이 문의 건의 마지막 중간 안내)가 마지막으로 연 때보다 뒤다. 말이 없으면 거짓이고,
     * 한 번도 열지 않았으면 말이 있기만 하면 참이다. {@code GREATEST}는 비어 있는 쪽을 건너뛴다. 별칭 {@code i}가 문의다.
     */
    private static final String UNREAD =
            """
            COALESCE(
                GREATEST(
                    i.answered_at,
                    (SELECT max(n.created_at)
                       FROM support_cases c JOIN support_progress_notes n ON n.case_id = c.id
                      WHERE c.inquiry_id = i.id))
                > COALESCE(i.seen_at, '-infinity'::timestamptz),
                false)""";

    private final JdbcTemplate jdbc;

    /** 한 건 더 읽어서 다음 페이지가 있는지 본다. 정렬과 커서가 {@code idx_inquiries_user_created_at}을 탄다. */
    @Override
    public CursorPage<InquirySummary> findPage(UUID userId, String cursor, int limit) {
        List<Object> arguments = new ArrayList<>();
        arguments.add(userId);
        StringBuilder where = new StringBuilder(" WHERE i.user_id = ?");
        Cursor after = Cursor.decode(cursor);
        if (after != null) {
            where.append(" AND (i.created_at, i.id) < (?, ?)");
            arguments.add(Timestamp.from(after.createdAt()));
            arguments.add(after.id());
        }
        arguments.add(limit + 1);

        List<InquirySummary> rows = jdbc.query(
                "SELECT i.id, i.category, i.title, i.status, i.created_at, i.answered_at, "
                        + UNREAD
                        + " AS unread_answer FROM inquiries i"
                        + where
                        + " ORDER BY i.created_at DESC, i.id DESC LIMIT ?",
                (rs, rowNumber) -> summary(rs),
                arguments.toArray());

        boolean hasNext = rows.size() > limit;
        List<InquirySummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast()) : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }

    @Override
    public Optional<InquiryDetail> findOwn(UUID userId, UUID inquiryId) {
        List<Row> found = jdbc.query(
                """
                SELECT id, category, title, content, status, created_at, answer, answered_at,
                       answered_via = 'AUTO' AS answered_directly
                FROM inquiries
                WHERE id = ? AND user_id = ?
                """,
                (rs, rowNumber) -> row(rs),
                inquiryId,
                userId);
        return found.stream().findFirst().map(row -> row.with(notes(userId, inquiryId)));
    }

    /** 이 문의의 건에 남은 중간 안내, 오래된 것부터. 보낸 관리자는 읽지 않는다. 주인 조건을 여기서도 한 번 더 건다. */
    private List<InquiryNote> notes(UUID userId, UUID inquiryId) {
        return jdbc.query(
                """
                SELECT n.body, n.created_at
                  FROM support_progress_notes n
                  JOIN support_cases c ON c.id = n.case_id
                  JOIN inquiries i ON i.id = c.inquiry_id
                 WHERE i.id = ? AND i.user_id = ?
                 ORDER BY n.created_at, n.id
                """,
                (rs, rowNumber) -> new InquiryNote(rs.getString("body"), instant(rs, "created_at")),
                inquiryId,
                userId);
    }

    /** 연 때마다 적는다. 두 기기에서 엇갈려 들어와도 더 늦은 때가 남는다. */
    @Override
    public void markSeen(UUID userId, UUID inquiryId, Instant seenAt) {
        Timestamp at = Timestamp.from(seenAt);
        jdbc.update(
                "UPDATE inquiries SET seen_at = GREATEST(seen_at, ?) WHERE id = ? AND user_id = ?",
                at,
                inquiryId,
                userId);
    }

    /** 내 문의를 {@code idx_inquiries_user_created_at}으로 읽고 문의마다 건과 안내를 색인으로 찾는다. */
    @Override
    public long countUnread(UUID userId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM inquiries i WHERE i.user_id = ? AND " + UNREAD, Long.class, userId);
        return count == null ? 0 : count;
    }

    private static InquirySummary summary(ResultSet rs) throws SQLException {
        return new InquirySummary(
                rs.getObject("id", UUID.class),
                InquiryCategory.valueOf(rs.getString("category")),
                rs.getString("title"),
                InquiryStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                instant(rs, "answered_at"),
                rs.getBoolean("unread_answer"));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(
                rs.getObject("id", UUID.class),
                InquiryCategory.valueOf(rs.getString("category")),
                rs.getString("title"),
                rs.getString("content"),
                InquiryStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                rs.getString("answer"),
                instant(rs, "answered_at"),
                rs.getBoolean("answered_directly"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** 문의 줄 하나. 중간 안내는 따로 읽어 붙인다. {@code answered_via}가 비어 있으면(답 없음) 바로 답한 것이 아니다. */
    private record Row(
            UUID id,
            InquiryCategory category,
            String title,
            String content,
            InquiryStatus status,
            Instant createdAt,
            String answer,
            Instant answeredAt,
            boolean answeredDirectly) {

        InquiryDetail with(List<InquiryNote> notes) {
            return new InquiryDetail(
                    id, category, title, content, status, createdAt, answer, answeredAt, notes, answeredDirectly);
        }
    }

    /** 접수 시각과 id를 함께 싣는다. 겉으로 읽히지 않게 감싸 두지만 비밀은 아니다 — 정렬 위치일 뿐이다. */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(InquirySummary last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.id();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        /** 읽을 수 없는 커서는 <b>없는 것으로 본다.</b> 첫 페이지가 나갈 뿐이라 오류로 세울 이유가 없다. */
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
