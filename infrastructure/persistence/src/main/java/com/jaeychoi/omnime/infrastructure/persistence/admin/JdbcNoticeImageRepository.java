package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImage;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageRepository;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageStatus;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 공지 사진. 콘솔의 공지 어댑터와 같은 이유로 SQL이다 — 묶음 맞추기를 읽고-고치고-쓰기 없이 문장 둘로 끝낸다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcNoticeImageRepository implements NoticeImageRepository {

    private static final String COLUMNS =
            "id, notice_id, object_key, url, mime_type, size_bytes, width, height, status, uploaded_by, created_at";

    private static final RowMapper<NoticeImage> ROW = (rs, index) -> new NoticeImage(
            rs.getObject("id", UUID.class),
            rs.getObject("notice_id", UUID.class),
            rs.getString("object_key"),
            rs.getString("url"),
            rs.getString("mime_type"),
            rs.getLong("size_bytes"),
            rs.getInt("width"),
            rs.getInt("height"),
            NoticeImageStatus.valueOf(rs.getString("status")),
            rs.getObject("uploaded_by", UUID.class),
            rs.getTimestamp("created_at").toInstant());

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void insert(NoticeImage image) {
        jdbc.update(
                """
                INSERT INTO notice_images
                       (id, notice_id, object_key, url, mime_type, size_bytes, width, height, status, uploaded_by)
                VALUES (:id, :noticeId, :objectKey, :url, :mimeType, :sizeBytes, :width, :height, :status, :uploadedBy)
                """,
                new MapSqlParameterSource()
                        .addValue("id", image.id())
                        .addValue("noticeId", image.noticeId())
                        .addValue("objectKey", image.objectKey())
                        .addValue("url", image.url())
                        .addValue("mimeType", image.mimeType())
                        .addValue("sizeBytes", image.sizeBytes())
                        .addValue("width", image.width())
                        .addValue("height", image.height())
                        .addValue("status", image.status().name())
                        .addValue("uploadedBy", image.uploadedBy()));
    }

    @Override
    public Optional<NoticeImage> markUploaded(UUID imageId) {
        return jdbc
                .query(
                        "UPDATE notice_images SET status = 'UPLOADED' WHERE id = :id RETURNING " + COLUMNS,
                        new MapSqlParameterSource("id", imageId),
                        ROW)
                .stream()
                .findFirst();
    }

    @Override
    public List<NoticeImage> findByUrls(Collection<String> urls) {
        if (urls.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM notice_images WHERE url IN (:urls)",
                new MapSqlParameterSource("urls", urls),
                ROW);
    }

    /** 두 문장이 한 트랜잭션 안에서 돈다 — 트랜잭션은 공지 저장 유스케이스가 연다. 중간에 끊기면 공지 저장까지 함께 되돌아간다. */
    @Override
    public void replaceLinks(UUID noticeId, Collection<UUID> imageIds) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("noticeId", noticeId).addValue("ids", imageIds);
        if (imageIds.isEmpty()) {
            jdbc.update("UPDATE notice_images SET notice_id = NULL WHERE notice_id = :noticeId", params);
            return;
        }
        jdbc.update(
                "UPDATE notice_images SET notice_id = NULL WHERE notice_id = :noticeId AND id NOT IN (:ids)", params);
        jdbc.update("UPDATE notice_images SET notice_id = :noticeId WHERE id IN (:ids)", params);
    }

    @Override
    public List<NoticeImage> findUnlinkedCreatedBefore(Instant cutoff, int limit) {
        return jdbc.query(
                """
                SELECT %s
                  FROM notice_images
                 WHERE notice_id IS NULL AND created_at < :cutoff
                 ORDER BY created_at
                 LIMIT :limit
                """
                        .formatted(COLUMNS),
                new MapSqlParameterSource()
                        .addValue("cutoff", Timestamp.from(cutoff))
                        .addValue("limit", limit),
                ROW);
    }

    @Override
    public boolean deleteIfUnlinked(UUID imageId) {
        return jdbc.update(
                        "DELETE FROM notice_images WHERE id = :id AND notice_id IS NULL",
                        new MapSqlParameterSource("id", imageId))
                == 1;
    }
}
