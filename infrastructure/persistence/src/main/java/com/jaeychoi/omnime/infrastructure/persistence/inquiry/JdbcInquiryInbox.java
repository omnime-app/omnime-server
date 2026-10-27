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
 * <p>모든 질의가 {@code user_id = ?}를 건다. 남의 문의는 없는 것과 같다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcInquiryInbox implements InquiryInbox {

    private static final String CURSOR_SEPARATOR = "|";

    private final JdbcTemplate jdbc;

    /** 한 건 더 읽어서 다음 페이지가 있는지 본다. 정렬과 커서가 {@code idx_inquiries_user_created_at}을 탄다. */
    @Override
    public CursorPage<InquirySummary> findPage(UUID userId, String cursor, int limit) {
        List<Object> arguments = new ArrayList<>();
        arguments.add(userId);
        StringBuilder where = new StringBuilder(" WHERE user_id = ?");
        Cursor after = Cursor.decode(cursor);
        if (after != null) {
            where.append(" AND (created_at, id) < (?, ?)");
            arguments.add(Timestamp.from(after.createdAt()));
            arguments.add(after.id());
        }
        arguments.add(limit + 1);

        List<InquirySummary> rows = jdbc.query(
                "SELECT id, category, title, status, created_at, answered_at,"
                        + " (status = 'ANSWERED' AND answer_seen_at IS NULL) AS unread_answer"
                        + " FROM inquiries"
                        + where
                        + " ORDER BY created_at DESC, id DESC LIMIT ?",
                (rs, rowNumber) -> summary(rs),
                arguments.toArray());

        boolean hasNext = rows.size() > limit;
        List<InquirySummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast()) : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }

    @Override
    public Optional<InquiryDetail> findOwn(UUID userId, UUID inquiryId) {
        List<InquiryDetail> found = jdbc.query(
                """
                SELECT id, category, title, content, status, created_at, answer, answered_at, answer_seen_at
                FROM inquiries
                WHERE id = ? AND user_id = ?
                """,
                (rs, rowNumber) -> detail(rs),
                inquiryId,
                userId);
        return found.stream().findFirst();
    }

    /** 조건을 {@code WHERE}에 실어 쓰기 한 번으로 끝낸다 — 두 기기에서 같이 열어도 처음 연 때가 남는다. */
    @Override
    public void markAnswerSeen(UUID userId, UUID inquiryId, Instant seenAt) {
        jdbc.update(
                """
                UPDATE inquiries SET answer_seen_at = ?
                 WHERE id = ? AND user_id = ? AND status = 'ANSWERED' AND answer_seen_at IS NULL
                """,
                Timestamp.from(seenAt),
                inquiryId,
                userId);
    }

    /** {@code idx_inquiries_unread_answer}(부분 색인)를 탄다. */
    @Override
    public long countUnreadAnswers(UUID userId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM inquiries WHERE user_id = ? AND status = 'ANSWERED' AND answer_seen_at IS NULL",
                Long.class,
                userId);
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

    private static InquiryDetail detail(ResultSet rs) throws SQLException {
        return new InquiryDetail(
                rs.getObject("id", UUID.class),
                InquiryCategory.valueOf(rs.getString("category")),
                rs.getString("title"),
                rs.getString("content"),
                InquiryStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                rs.getString("answer"),
                instant(rs, "answered_at"),
                instant(rs, "answer_seen_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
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
