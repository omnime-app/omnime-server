package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImage;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 공지 사진 어댑터를 실제 Postgres에 걸어 본다. 못 박는 것은 묶음 맞추기(다른 공지 것은 건드리지 않음), 정리 대상 고르기(묶인 것·새것 제외),
 * 그리고 공지를 지우면 사진 행은 남고 묶음만 풀리는 것이다 — 저장소 삭제는 정리 작업 한 곳에서만 한다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class NoticeImageBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private NamedParameterJdbcTemplate named;

    private JdbcNoticeImageRepository images;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        images = new JdbcNoticeImageRepository(named);
        jdbc.update("DELETE FROM notice_images");
        jdbc.update("DELETE FROM notices");
        adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role) VALUES (?, ?, 'x', 'OPERATOR')",
                adminId,
                adminId + "@admin.test");
    }

    @Test
    void storesAPendingImageAndMarksItUploaded() {
        NoticeImage image = pending();

        assertThat(images.markUploaded(image.id()))
                .get()
                .extracting(NoticeImage::status, NoticeImage::url, NoticeImage::width)
                .containsExactly(NoticeImageStatus.UPLOADED, image.url(), 1600);
        assertThat(images.markUploaded(UUID.randomUUID())).isEmpty();
        assertThat(images.findByUrls(List.of(image.url(), "https://nowhere/x.jpg")))
                .extracting(NoticeImage::id)
                .containsExactly(image.id());
        assertThat(images.findByUrls(List.of())).isEmpty();
    }

    @Test
    void replacingLinksTouchesOnlyThatNotice() {
        UUID notice = notice();
        UUID other = notice();
        NoticeImage kept = pending();
        NoticeImage removed = pending();
        NoticeImage elsewhere = pending();
        images.replaceLinks(other, List.of(elsewhere.id()));
        images.replaceLinks(notice, List.of(kept.id(), removed.id()));

        images.replaceLinks(notice, List.of(kept.id()));

        assertThat(noticeOf(kept)).isEqualTo(notice);
        assertThat(noticeOf(removed)).isNull();
        assertThat(noticeOf(elsewhere)).isEqualTo(other);

        images.replaceLinks(notice, List.of());
        assertThat(noticeOf(kept)).isNull();
    }

    @Test
    void picksOnlyOldUnlinkedImagesForCleanUp() {
        NoticeImage old = pending();
        NoticeImage fresh = pending();
        NoticeImage linkedOld = pending();
        images.replaceLinks(notice(), List.of(linkedOld.id()));
        age(old, "2026-10-01T00:00:00Z");
        age(linkedOld, "2026-10-01T00:00:00Z");
        age(fresh, "2026-10-23T00:00:00Z");

        assertThat(images.findUnlinkedCreatedBefore(Instant.parse("2026-10-22T00:00:00Z"), 100))
                .extracting(NoticeImage::id)
                .containsExactly(old.id());
        assertThat(images.deleteIfUnlinked(linkedOld.id()))
                .as("다시 묶인 것은 지우지 않는다")
                .isFalse();
        assertThat(images.deleteIfUnlinked(old.id())).isTrue();
    }

    @Test
    void deletingTheNoticeReleasesItsImagesButKeepsTheRows() {
        UUID notice = notice();
        NoticeImage image = pending();
        images.replaceLinks(notice, List.of(image.id()));

        jdbc.update("DELETE FROM notices WHERE id = ?", notice);

        assertThat(noticeOf(image)).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notice_images", Long.class))
                .isEqualTo(1);
    }

    private NoticeImage pending() {
        UUID id = UUID.randomUUID();
        NoticeImage image = new NoticeImage(
                id,
                null,
                "public/notices/" + id + ".jpg",
                "https://cdn.test/public/notices/" + id + ".jpg",
                "image/jpeg",
                2048,
                1600,
                900,
                NoticeImageStatus.PENDING,
                adminId,
                null);
        images.insert(image);
        return image;
    }

    private UUID notice() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO notices (id, title, content, pinned, published_at) VALUES (?, '공지', '본문', false, now())",
                id);
        return id;
    }

    private UUID noticeOf(NoticeImage image) {
        return jdbc.queryForObject("SELECT notice_id FROM notice_images WHERE id = ?", UUID.class, image.id());
    }

    private void age(NoticeImage image, String createdAt) {
        jdbc.update(
                "UPDATE notice_images SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.parse(createdAt)),
                image.id());
    }
}
