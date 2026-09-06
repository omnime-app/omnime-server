package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeDetail;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeRepository;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeSummary;
import com.jaeychoi.omnime.domain.admin.notice.NoticeDraft;
import com.jaeychoi.omnime.domain.admin.notice.NoticeEdit;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 콘솔이 보는 공지. 사용자용 어댑터와 같은 표를 읽지만 <b>발행 여부로 거르지 않는다</b> — 예약해 둔
 * 글도 목록에 있어야 고칠 수 있다.
 *
 * <p>JPA가 아니라 {@link JdbcTemplate}인 이유는 부분 수정 때문이다. 엔티티로 하면 준 칸만 바꾸기
 * 위해 읽고-고치고-쓰는 세 걸음이 되고, 그 사이에 다른 관리자가 저장하면 그 수정이 사라진다.
 * 여기서는 준 칸만 {@code COALESCE}로 덮어 한 문장으로 끝낸다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminNoticeRepository implements AdminNoticeRepository {

    private static final RowMapper<AdminNoticeDetail> DETAIL = (rs, index) -> new AdminNoticeDetail(
            rs.getObject("id", UUID.class),
            rs.getString("title"),
            rs.getString("content"),
            rs.getBoolean("pinned"),
            rs.getTimestamp("published_at").toInstant(),
            rs.getTimestamp("created_at").toInstant());

    private final JdbcTemplate jdbc;

    /**
     * 총 건수를 함께 센다. 게시판은 "몇 쪽 중 몇 쪽"을 보여야 하고, 공지는 수백 건을 넘지 않아
     * 세는 값이 싸다 — 보류함처럼 무한히 자라는 목록과 갈리는 지점이다.
     */
    @Override
    public PageResult<AdminNoticeSummary> findPage(PageRequest pageRequest) {
        List<AdminNoticeSummary> content = jdbc.query(
                """
                SELECT id, title, pinned, published_at, created_at
                  FROM notices
                 ORDER BY pinned DESC, published_at DESC, id DESC
                 LIMIT ? OFFSET ?
                """,
                (rs, index) -> new AdminNoticeSummary(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        rs.getBoolean("pinned"),
                        rs.getTimestamp("published_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant()),
                pageRequest.size(),
                (long) pageRequest.page() * pageRequest.size());
        Long total = jdbc.queryForObject("SELECT count(*) FROM notices", Long.class);
        return new PageResult<>(content, pageRequest.page(), pageRequest.size(), total == null ? 0 : total);
    }

    @Override
    public Optional<AdminNoticeDetail> findDetail(UUID noticeId) {
        return jdbc
                .query(
                        "SELECT id, title, content, pinned, published_at, created_at FROM notices WHERE id = ?",
                        DETAIL,
                        noticeId)
                .stream()
                .findFirst();
    }

    @Override
    public AdminNoticeDetail insert(UUID noticeId, NoticeDraft draft) {
        return jdbc.queryForObject(
                """
                INSERT INTO notices (id, title, content, pinned, published_at)
                VALUES (?, ?, ?, ?, ?)
                RETURNING id, title, content, pinned, published_at, created_at
                """,
                DETAIL,
                noticeId,
                draft.title(),
                draft.content(),
                draft.pinned(),
                Timestamp.from(draft.publishedAt()));
    }

    /**
     * {@code COALESCE}로 준 칸만 덮는다. 읽고-고치고-쓰지 않는 이유는 그 사이에 다른 관리자가 저장한
     * 수정을 되돌리기 때문이다.
     */
    @Override
    public Optional<AdminNoticeDetail> update(UUID noticeId, NoticeEdit edit) {
        List<AdminNoticeDetail> updated = jdbc.query(
                """
                UPDATE notices
                   SET title        = COALESCE(?, title),
                       content      = COALESCE(?, content),
                       pinned       = COALESCE(?, pinned),
                       published_at = COALESCE(?, published_at)
                 WHERE id = ?
                RETURNING id, title, content, pinned, published_at, created_at
                """,
                DETAIL,
                edit.title(),
                edit.content(),
                edit.pinned(),
                timestampOrNull(edit.publishedAt()),
                noticeId);
        return updated.stream().findFirst();
    }

    @Override
    public boolean deleteById(UUID noticeId) {
        return jdbc.update("DELETE FROM notices WHERE id = ?", noticeId) == 1;
    }

    private static Timestamp timestampOrNull(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
