package com.jaeychoi.omnime.domain.admin.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
import com.jaeychoi.omnime.domain.admin.notice.image.InMemoryNoticeImageRepository;
import com.jaeychoi.omnime.domain.admin.notice.image.MarkdownImageUrls;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImage;
import com.jaeychoi.omnime.domain.admin.notice.image.RequestNoticeImageUpload;

/**
 * 수정의 두 축을 고정한다 — <b>보내지 않은 칸은 그대로 두는가</b>와 <b>고친 것도 남는가</b>.
 *
 * <p>앞의 것이 무너지면 두 관리자가 같은 공지를 열어 두었을 때 나중 저장이 앞의 수정을 통째로
 * 되돌린다. 뒤의 것이 무너지면 사용자가 이미 읽은 글이 언제 무엇으로 바뀌었는지 답할 자리가 없다.
 */
class EditNoticeTest {

    private static final Instant NOW = Instant.parse("2026-09-06T09:00:00Z");

    private InMemoryAdminNoticeRepository notices;
    private InMemoryAdminAuditLogRepository logs;
    private EditNotice editNotice;
    private UUID adminId;
    private UUID noticeId;
    private InMemoryNoticeImageRepository images;
    private FakeNoticeImageStorage storage;
    private AttachNoticeImages attach;

    @BeforeEach
    void setUp() {
        notices = new InMemoryAdminNoticeRepository();
        logs = new InMemoryAdminAuditLogRepository();
        images = new InMemoryNoticeImageRepository();
        storage = new FakeNoticeImageStorage();
        attach = new AttachNoticeImages(images, new MarkdownImageUrls(), storage);
        editNotice = new EditNotice(notices, new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)), attach);
        adminId = UUID.randomUUID();
        noticeId = UUID.randomUUID();
        notices.store(AdminNoticeFixtures.published(noticeId, NOW));
    }

    @Test
    @DisplayName("제목만 보내면 본문과 발행 시각은 그대로다")
    void leavesTheFieldsThatWereNotSentAlone() {
        AdminNoticeDetail edited =
                editNotice.edit(adminId, noticeId, new NoticeEdit("고친 제목", null, null, null), "203.0.113.7");

        assertThat(edited)
                .extracting(
                        AdminNoticeDetail::title,
                        AdminNoticeDetail::content,
                        AdminNoticeDetail::pinned,
                        AdminNoticeDetail::publishedAt)
                .containsExactly("고친 제목", "오늘 새벽 2시부터 30분간 점검합니다", false, NOW);
    }

    /** 고정을 <b>내리는</b> 수정. {@code false}는 "안 보냈다"가 아니라 값이므로 반영되어야 한다. */
    @Test
    @DisplayName("고정을 false로 내리는 것도 수정이다")
    void unpinsWhenPinnedIsSentAsFalse() {
        notices.store(new AdminNoticeDetail(noticeId, "고정 공지", "본문", true, NOW, AdminNoticeFixtures.CREATED_AT));

        AdminNoticeDetail edited =
                editNotice.edit(adminId, noticeId, new NoticeEdit(null, null, false, null), "203.0.113.7");

        assertThat(edited.pinned()).isFalse();
    }

    @Test
    @DisplayName("고치면 EDIT_NOTICE가 남는다")
    void recordsTheEdit() {
        editNotice.edit(adminId, noticeId, new NoticeEdit("고친 제목", null, null, null), "203.0.113.7");

        assertThat(logs.appended())
                .singleElement()
                .extracting(AdminAuditLog::adminId, AdminAuditLog::action, AdminAuditLog::targetId)
                .containsExactly(adminId, AdminAuditAction.EDIT_NOTICE, noticeId);
    }

    /**
     * 바꿀 것을 하나도 주지 않은 수정은 요청 자체가 잘못된 것이다. 통과시키면 아무것도 하지 않은
     * 호출이 감사 로그에 "고쳤다"로 쌓여, 나중에 실제 수정을 찾을 수 없게 된다.
     */
    @Test
    @DisplayName("빈 수정은 거절하고 기록도 남기지 않는다")
    void refusesAnEditThatChangesNothing() {
        assertThatThrownBy(
                        () -> editNotice.edit(adminId, noticeId, new NoticeEdit(null, null, null, null), "203.0.113.7"))
                .isInstanceOf(NoticeEditIsEmptyException.class);

        assertThat(logs.appended()).isEmpty();
    }

    /** 없는 공지를 고치려 한 것은 수정이 아니다. 헛짚음이 실제 수정과 같은 무게로 섞이면 안 된다. */
    @Test
    @DisplayName("없는 공지를 고치려 하면 404이고 기록도 남지 않는다")
    void doesNotRecordAMiss() {
        assertThatThrownBy(() -> editNotice.edit(
                        adminId, UUID.randomUUID(), new NoticeEdit("고친 제목", null, null, null), "203.0.113.7"))
                .isInstanceOf(AdminNoticeNotFoundException.class);

        assertThat(logs.appended()).isEmpty();
    }

    /** 제목만 고치는 것은 본문을 보내지 않은 것이다. 그때 사진 묶음을 "본문에 사진 없음"으로 맞추면 사진이 전부 풀려 지워진다. */
    @Test
    void anEditWithoutTheBodyLeavesTheImagesLinked() {
        NoticeImage image = uploadedImage();
        attach.attach(noticeId, List.of(image.id()));

        editNotice.edit(adminId, noticeId, new NoticeEdit("고친 제목", null, null, null), "203.0.113.7");

        assertThat(images.get(image.id()).noticeId()).isEqualTo(noticeId);
    }

    @Test
    void anEditedBodyDecidesWhichImagesStay() {
        NoticeImage kept = uploadedImage();
        NoticeImage removed = uploadedImage();
        NoticeImage added = uploadedImage();
        attach.attach(noticeId, List.of(kept.id(), removed.id()));

        editNotice.edit(
                adminId,
                noticeId,
                new NoticeEdit(null, "![](" + kept.url() + ")\n\n![](" + added.url() + ")", null, null),
                "203.0.113.7");

        assertThat(images.get(kept.id()).noticeId()).isEqualTo(noticeId);
        assertThat(images.get(added.id()).noticeId()).isEqualTo(noticeId);
        assertThat(images.get(removed.id()).noticeId()).isNull();
    }

    private NoticeImage uploadedImage() {
        UUID id = new RequestNoticeImageUpload(images, storage)
                .request(adminId, "image/jpeg", 10, 10, 10)
                .imageId();
        return new CompleteNoticeImageUpload(images).complete(id);
    }
}
