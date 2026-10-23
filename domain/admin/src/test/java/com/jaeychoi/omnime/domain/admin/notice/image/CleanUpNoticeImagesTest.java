package com.jaeychoi.omnime.domain.admin.notice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class CleanUpNoticeImagesTest {

    private static final Instant NOW = Instant.parse("2026-10-24T12:00:00Z");

    private final InMemoryNoticeImageRepository images = new InMemoryNoticeImageRepository();
    private final FakeNoticeImageStorage storage = new FakeNoticeImageStorage();
    private final RequestNoticeImageUpload request = new RequestNoticeImageUpload(images, storage);
    private final CleanUpNoticeImages cleanUp =
            new CleanUpNoticeImages(images, storage, Duration.ofDays(1), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void deletesUnlinkedImagesOlderThanADayFromStorageAndTable() {
        NoticeImage old = upload(NOW.minus(Duration.ofHours(25)));
        NoticeImage fresh = upload(NOW.minus(Duration.ofHours(23)));
        NoticeImage linked = upload(NOW.minus(Duration.ofDays(30)));
        images.replaceLinks(UUID.randomUUID(), List.of(linked.id()));

        assertThat(cleanUp.run()).isEqualTo(1);

        assertThat(storage.deleted).containsExactly(old.objectKey());
        assertThat(images.get(old.id())).isNull();
        assertThat(images.get(fresh.id())).as("쓰는 중일 수 있다").isNotNull();
        assertThat(images.get(linked.id())).isNotNull();
    }

    /** 저장소 삭제가 실패하면 행이 남아야 다음 차례가 다시 지운다. 행부터 지우면 그 파일은 영영 남는다. */
    @Test
    void keepsTheRowWhenStorageDeletionFails() {
        NoticeImage old = upload(NOW.minus(Duration.ofDays(2)));
        storage.failDeleteWith = new IllegalStateException("storage down");

        assertThatThrownBy(cleanUp::run).isInstanceOf(IllegalStateException.class);

        assertThat(images.get(old.id())).isNotNull();
    }

    private NoticeImage upload(Instant at) {
        images.createdAt(at);
        return images.get(
                request.request(UUID.randomUUID(), "image/jpeg", 10, 10, 10).imageId());
    }
}
