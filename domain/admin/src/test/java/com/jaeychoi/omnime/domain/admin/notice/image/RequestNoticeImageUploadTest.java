package com.jaeychoi.omnime.domain.admin.notice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class RequestNoticeImageUploadTest {

    private final InMemoryNoticeImageRepository images = new InMemoryNoticeImageRepository();
    private final FakeNoticeImageStorage storage = new FakeNoticeImageStorage();
    private final RequestNoticeImageUpload request = new RequestNoticeImageUpload(images, storage);
    private final UUID adminId = UUID.randomUUID();

    @Test
    void keepsTheImageUnlinkedAndPendingUnderAServerChosenPublicKey() {
        RequestedNoticeImageUpload requested = request.request(adminId, "image/jpeg", 2048, 1600, 900);

        NoticeImage image = images.get(requested.imageId());
        assertThat(image.objectKey()).isEqualTo("public/notices/" + requested.imageId() + ".jpg");
        assertThat(image.url()).isEqualTo(FakeNoticeImageStorage.BASE + image.objectKey());
        assertThat(image.status()).isEqualTo(NoticeImageStatus.PENDING);
        assertThat(image.noticeId()).isNull();
        assertThat(image.uploadedBy()).isEqualTo(adminId);
        assertThat(image.width()).isEqualTo(1600);
        assertThat(requested.uploadUrl().toString()).contains(image.objectKey()).contains("size=2048");
    }

    /** HEIC는 관리자 페이지가 바꿔서 보낸다. 저장소에 HEIC가 놓이면 크롬에서 열리지 않는다. */
    @Test
    void refusesTypesOtherThanJpegPngAndWebp() {
        assertThatThrownBy(() -> request.request(adminId, "image/heic", 2048, 10, 10))
                .isInstanceOf(UnsupportedNoticeImageTypeException.class);
        assertThat(request.request(adminId, "image/webp", 2048, 10, 10).imageId())
                .isNotNull();
    }

    @Test
    void refusesEmptyAndOversizedFiles() {
        assertThatThrownBy(() -> request.request(adminId, "image/png", 0, 10, 10))
                .isInstanceOf(NoticeImageTooLargeException.class);
        assertThatThrownBy(() ->
                        request.request(adminId, "image/png", RequestNoticeImageUpload.MAX_SIZE_BYTES + 1, 10, 10))
                .isInstanceOf(NoticeImageTooLargeException.class);
        assertThat(images.all()).isEmpty();
    }

    @Test
    void completingMarksItUploadedAndUnknownIdsAreNotFound() {
        UUID id = request.request(adminId, "image/jpeg", 2048, 10, 10).imageId();
        CompleteNoticeImageUpload complete = new CompleteNoticeImageUpload(images);

        assertThat(complete.complete(id).status()).isEqualTo(NoticeImageStatus.UPLOADED);
        assertThat(complete.complete(id).status()).as("두 번 알려도 같은 답").isEqualTo(NoticeImageStatus.UPLOADED);
        assertThatThrownBy(() -> complete.complete(UUID.randomUUID())).isInstanceOf(NoticeImageNotFoundException.class);
    }
}
