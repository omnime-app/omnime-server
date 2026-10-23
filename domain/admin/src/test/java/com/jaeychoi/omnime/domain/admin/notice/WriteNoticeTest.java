package com.jaeychoi.omnime.domain.admin.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.notice.image.AttachNoticeImages;
import com.jaeychoi.omnime.domain.admin.notice.image.CompleteNoticeImageUpload;
import com.jaeychoi.omnime.domain.admin.notice.image.FakeNoticeImageStorage;
import com.jaeychoi.omnime.domain.admin.notice.image.ForeignNoticeImageException;
import com.jaeychoi.omnime.domain.admin.notice.image.InMemoryNoticeImageRepository;
import com.jaeychoi.omnime.domain.admin.notice.image.MarkdownImageUrls;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImage;
import com.jaeychoi.omnime.domain.admin.notice.image.RequestNoticeImageUpload;
import com.jaeychoi.omnime.support.common.PageRequest;

/**
 * 공지는 사용자 전체에게 나가는 글이다. 그래서 여기서 고정하는 것은 저장이 아니라 <b>누가 썼는지가
 * 함께 남는가</b>이다 — 나중에 "이 글 누가 올렸나"를 답할 자리가 이 로그 말고는 없다.
 */
class WriteNoticeTest {

    private static final Instant NOW = Instant.parse("2026-09-06T09:00:00Z");

    private InMemoryAdminNoticeRepository notices;
    private InMemoryAdminAuditLogRepository logs;
    private WriteNotice writeNotice;
    private UUID adminId;
    private InMemoryNoticeImageRepository images;
    private FakeNoticeImageStorage storage;

    @BeforeEach
    void setUp() {
        notices = new InMemoryAdminNoticeRepository();
        logs = new InMemoryAdminAuditLogRepository();
        images = new InMemoryNoticeImageRepository();
        storage = new FakeNoticeImageStorage();
        writeNotice = new WriteNotice(
                notices,
                new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)),
                new AttachNoticeImages(images, new MarkdownImageUrls(), storage));
        adminId = UUID.randomUUID();
    }

    @Test
    @DisplayName("쓴 공지의 id로 PUBLISH_NOTICE가 남는다")
    void recordsWhoWroteIt() {
        AdminNoticeDetail written =
                writeNotice.write(adminId, new NoticeDraft("점검 안내", "오늘 새벽 2시", false, NOW), "203.0.113.7");

        assertThat(logs.appended())
                .singleElement()
                .extracting(
                        AdminAuditLog::adminId,
                        AdminAuditLog::action,
                        AdminAuditLog::targetType,
                        AdminAuditLog::targetId)
                .containsExactly(adminId, AdminAuditAction.PUBLISH_NOTICE, "notice", written.id());
    }

    /**
     * <b>발행 시각을 앞으로 두는 것이 곧 예약이다.</b> 별도 상태나 워커를 두지 않으므로, 쓰기가 그
     * 시각을 그대로 들고 가지 않으면 예약이라는 기능 자체가 없어진다.
     */
    @Test
    @DisplayName("앞으로 잡은 발행 시각이 그대로 저장된다")
    void keepsAFuturePublicationTimeAsGiven() {
        Instant tomorrow = NOW.plusSeconds(86_400);

        AdminNoticeDetail written =
                writeNotice.write(adminId, new NoticeDraft("예약 공지", "내일 올라간다", true, tomorrow), "203.0.113.7");

        assertThat(written)
                .extracting(AdminNoticeDetail::publishedAt, AdminNoticeDetail::pinned)
                .containsExactly(tomorrow, true);
        assertThat(notices.findDetail(written.id())).isPresent();
    }

    /** id는 저장소가 아니라 유스케이스가 만든다. 두 번 써서 같은 id가 나오면 뒤엣것이 앞엣것을 덮는다. */
    @Test
    void givesEachNoticeItsOwnId() {
        UUID first = writeNotice
                .write(adminId, new NoticeDraft("첫 공지", "본문", false, NOW), "203.0.113.7")
                .id();
        UUID second = writeNotice
                .write(adminId, new NoticeDraft("둘째 공지", "본문", false, NOW), "203.0.113.7")
                .id();

        assertThat(first).isNotEqualTo(second);
        assertThat(notices.findPage(new PageRequest(0, 20)).totalElements()).isEqualTo(2);
    }

    @Test
    void attachesTheImagesInTheBodyToTheNewNotice() {
        NoticeImage image = uploadedImage();

        AdminNoticeDetail written = writeNotice.write(
                adminId, new NoticeDraft("새 위젯", "![위젯](" + image.url() + ")", false, NOW), "203.0.113.7");

        assertThat(images.get(image.id()).noticeId()).isEqualTo(written.id());
    }

    @Test
    void writesNothingWhenTheBodyHasAnImageFromAnotherSite() {
        assertThatThrownBy(() -> writeNotice.write(
                        adminId,
                        new NoticeDraft("새 위젯", "![](https://elsewhere.example/a.png)", false, NOW),
                        "203.0.113.7"))
                .isInstanceOf(ForeignNoticeImageException.class);

        assertThat(notices.findPage(new PageRequest(0, 20)).totalElements()).isZero();
        assertThat(logs.appended()).isEmpty();
    }

    private NoticeImage uploadedImage() {
        UUID id = new RequestNoticeImageUpload(images, storage)
                .request(adminId, "image/jpeg", 10, 10, 10)
                .imageId();
        return new CompleteNoticeImageUpload(images).complete(id);
    }
}
