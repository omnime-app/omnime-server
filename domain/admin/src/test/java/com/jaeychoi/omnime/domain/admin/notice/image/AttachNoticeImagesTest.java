package com.jaeychoi.omnime.domain.admin.notice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class AttachNoticeImagesTest {

    private final InMemoryNoticeImageRepository images = new InMemoryNoticeImageRepository();
    private final FakeNoticeImageStorage storage = new FakeNoticeImageStorage();
    private final RequestNoticeImageUpload request = new RequestNoticeImageUpload(images, storage);
    private final CompleteNoticeImageUpload complete = new CompleteNoticeImageUpload(images);
    private final AttachNoticeImages attach = new AttachNoticeImages(images, new MarkdownImageUrls(), storage);

    @Test
    void returnsTheImagesInTheOrderTheBodyMentionsThem() {
        NoticeImage first = uploaded();
        NoticeImage second = uploaded();

        assertThat(attach.verify(body(second, first, second), null)).containsExactly(second.id(), first.id());
    }

    @Test
    void aBodyWithoutImagesNeedsNothing() {
        assertThat(attach.verify("그냥 글", null)).isEmpty();
    }

    @Test
    void refusesMoreThanFortyImages() {
        List<NoticeImage> many =
                IntStream.range(0, 41).mapToObj(i -> uploaded()).toList();

        assertThatThrownBy(() -> attach.verify(body(many.toArray(NoticeImage[]::new)), null))
                .isInstanceOf(NoticeImageLimitExceededException.class);
        assertThat(attach.verify(body(many.subList(0, 40).toArray(NoticeImage[]::new)), null))
                .hasSize(40);
    }

    @Test
    void refusesPicturesFromOtherSites() {
        assertThatThrownBy(() -> attach.verify("![](https://elsewhere.example/a.png)", null))
                .isInstanceOf(ForeignNoticeImageException.class);
    }

    /** 우리 주소 모양인데 표에 없으면 정리된 것이다 — "다른 사이트"라고 하면 운영자가 엉뚱한 것을 고친다. */
    @Test
    void anOwnAddressThatNoLongerExistsIsUnavailableNotForeign() {
        String cleanedUp = FakeNoticeImageStorage.BASE + RequestNoticeImageUpload.OBJECT_KEY_PREFIX + "gone.jpg";

        assertThatThrownBy(() -> attach.verify("![](" + cleanedUp + ")", null))
                .isInstanceOf(NoticeImageUnavailableException.class);
    }

    @Test
    void refusesAnImageThatWasNeverFinishedUploading() {
        UUID pending =
                request.request(UUID.randomUUID(), "image/jpeg", 10, 10, 10).imageId();

        assertThatThrownBy(() -> attach.verify(body(images.get(pending)), null))
                .isInstanceOf(NoticeImageUnavailableException.class);
    }

    @Test
    void anImageBelongsToOneNoticeOnly() {
        NoticeImage image = uploaded();
        UUID owner = UUID.randomUUID();
        attach.attach(owner, List.of(image.id()));

        assertThat(attach.verify(body(image), owner)).as("자기 공지는 계속 쓸 수 있다").containsExactly(image.id());
        assertThatThrownBy(() -> attach.verify(body(image), UUID.randomUUID()))
                .isInstanceOf(NoticeImageUnavailableException.class);
        assertThatThrownBy(() -> attach.verify(body(image), null)).isInstanceOf(NoticeImageUnavailableException.class);
    }

    @Test
    void attachingLinksTheMentionedImagesAndReleasesTheOnesTakenOut() {
        UUID noticeId = UUID.randomUUID();
        NoticeImage kept = uploaded();
        NoticeImage removed = uploaded();
        NoticeImage elsewhere = uploaded();
        UUID otherNotice = UUID.randomUUID();
        attach.attach(otherNotice, List.of(elsewhere.id()));
        attach.attach(noticeId, List.of(kept.id(), removed.id()));

        attach.attach(noticeId, List.of(kept.id()));

        assertThat(images.get(kept.id()).noticeId()).isEqualTo(noticeId);
        assertThat(images.get(removed.id()).noticeId()).isNull();
        assertThat(images.get(elsewhere.id()).noticeId())
                .as("다른 공지 것은 건드리지 않는다")
                .isEqualTo(otherNotice);
    }

    private NoticeImage uploaded() {
        UUID id = request.request(UUID.randomUUID(), "image/jpeg", 10, 10, 10).imageId();
        return complete.complete(id);
    }

    private static String body(NoticeImage... pictures) {
        return java.util.Arrays.stream(pictures)
                .map(picture -> "![설명](" + picture.url() + ")")
                .collect(Collectors.joining("\n\n", "## 소제목\n\n", "\n\n끝"));
    }
}
