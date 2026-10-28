package com.jaeychoi.omnime.infrastructure.persistence.admin;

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

import com.jaeychoi.omnime.domain.admin.directory.MaskedEmail;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryDetail;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryRepository;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquirySummary;
import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAnswerOrigin;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 콘솔의 문의 훑기와 답변 쓰기. 회원 훑기와 같은 이유로 JPA가 아니라 {@link JdbcTemplate}이다 —
 * 돌아오는 것이 애그리거트가 아니라 작성자 닉네임과 답변자 이메일까지 붙인 화면 모양이고, 그것을
 * 엔티티로 실어 나르려면 화면 모양의 엔티티를 만들어야 한다.
 *
 * <p><b>목록은 본문을 읽지 않는다.</b> 감추는 것이 응답 조립이 아니라 질의 자체다 — {@code SELECT}에
 * 없으면 위쪽에서 실수로 흘릴 자리도 없다.
 *
 * <p><b>연락처는 여기서 가린다.</b> 원문이 이 클래스 밖으로 나가지 않는다. 이유는
 * {@link MaskedEmail}에 있다.
 *
 * <p>커서는 {@code (created_at, id)}다. 접수 시각만으로는 같은 순간에 들어온 두 건이 서로를 건너뛰게
 * 하고, id만으로는 화면의 정렬(최근 접수순)과 어긋난다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminInquiryRepository implements AdminInquiryRepository {

    private static final String CURSOR_SEPARATOR = "|";

    private final JdbcTemplate jdbc;

    /** 한 건 더 읽어서 다음 페이지가 있는지 본다. 따로 세면 목록과 별개의 조회가 한 번 더 든다. */
    @Override
    public CursorPage<AdminInquirySummary> findPage(String status, String cursor, int limit) {
        List<Object> arguments = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE TRUE");

        if (status != null) {
            where.append(" AND i.status = ?");
            arguments.add(status);
        }
        Cursor after = Cursor.decode(cursor);
        if (after != null) {
            where.append(" AND (i.created_at, i.id) < (?, ?)");
            arguments.add(Timestamp.from(after.createdAt()));
            arguments.add(after.id());
        }
        arguments.add(limit + 1);

        String sql = "SELECT i.id, i.category, i.title, i.status, i.created_at, i.answered_at, u.nickname"
                + " FROM inquiries i JOIN users u ON u.id = i.user_id"
                + where
                + " ORDER BY i.created_at DESC, i.id DESC LIMIT ?";

        List<AdminInquirySummary> rows = jdbc.query(sql, (rs, rowNumber) -> summary(rs), arguments.toArray());

        boolean hasNext = rows.size() > limit;
        List<AdminInquirySummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast()) : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }

    /**
     * 답변자는 {@code LEFT JOIN}이다. 아직 답하지 않은 문의가 대부분이고, 안쪽 조인으로 묶으면 그것들이
     * 통째로 사라진다.
     */
    @Override
    public Optional<AdminInquiryDetail> findDetail(UUID inquiryId) {
        List<AdminInquiryDetail> found = jdbc.query(
                """
                SELECT i.id, i.category, i.title, i.content, i.contact_email, i.status, i.created_at,
                       i.answer, i.answered_at, a.email AS answered_by_email,
                       u.id AS user_id, u.nickname
                FROM inquiries i
                JOIN users u ON u.id = i.user_id
                LEFT JOIN admins a ON a.id = i.answered_by
                WHERE i.id = ?
                """,
                (rs, rowNumber) -> detail(rs),
                inquiryId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.getFirst());
    }

    /**
     * 조건을 {@code WHERE}에 실어 <b>쓰기 한 번</b>으로 끝낸다. 읽어서 확인하고 쓰면 그 사이에 다른
     * 관리자가 답할 수 있고, 그러면 먼저 나간 답이 조용히 덮인다.
     */
    @Override
    public boolean answerIfUnanswered(
            UUID inquiryId, String answer, UUID answeredBy, Instant answeredAt, InquiryAnswerOrigin origin) {
        int updated = jdbc.update(
                """
                UPDATE inquiries
                   SET answer = ?, answered_by = ?, answered_at = ?, status = ?, answered_via = ?
                 WHERE id = ? AND answer IS NULL
                """,
                answer,
                answeredBy,
                Timestamp.from(answeredAt),
                InquiryStatus.ANSWERED.name(),
                origin.name(),
                inquiryId);
        return updated == 1;
    }

    private static AdminInquirySummary summary(ResultSet rs) throws SQLException {
        return new AdminInquirySummary(
                rs.getObject("id", UUID.class),
                rs.getString("category"),
                rs.getString("title"),
                rs.getString("status"),
                instant(rs, "created_at"),
                instant(rs, "answered_at"),
                rs.getString("nickname"));
    }

    private static AdminInquiryDetail detail(ResultSet rs) throws SQLException {
        return new AdminInquiryDetail(
                rs.getObject("id", UUID.class),
                rs.getString("category"),
                rs.getString("title"),
                rs.getString("content"),
                MaskedEmail.of(rs.getString("contact_email")),
                rs.getString("status"),
                instant(rs, "created_at"),
                rs.getString("answer"),
                instant(rs, "answered_at"),
                rs.getString("answered_by_email"),
                rs.getObject("user_id", UUID.class),
                rs.getString("nickname"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** 접수 시각과 id를 함께 싣는다. 겉으로 읽히지 않게 감싸 두지만 비밀은 아니다 — 정렬 위치일 뿐이다. */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(AdminInquirySummary last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.id();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes());
        }

        /** 읽을 수 없는 커서는 <b>없는 것으로 본다.</b> 첫 페이지가 나갈 뿐이라 오류로 세울 이유가 없다. */
        static Cursor decode(String cursor) {
            if (cursor == null || cursor.isBlank()) {
                return null;
            }
            try {
                String raw = new String(Base64.getUrlDecoder().decode(cursor));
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
