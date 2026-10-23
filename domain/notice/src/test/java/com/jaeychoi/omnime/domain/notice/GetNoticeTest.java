package com.jaeychoi.omnime.domain.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GetNoticeTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final InMemoryNoticeRepository notices = new InMemoryNoticeRepository();
    private final Map<String, NoticeImageSize> sizes = Map.of("https://img/a.jpg", new NoticeImageSize(1600, 900));

    /** 본문과 받은 사진 크기를 그대로 덩어리 하나로 돌려준다 — 읽은 것이 무엇이었는지 시험이 볼 수 있게. */
    private final NoticeBodyReader echoReader = (markdown, imageSizes) -> List.of(
            new NoticeBlock.Paragraph(List.of(new NoticeSpan(markdown + "|" + imageSizes.keySet(), false, null))));

    private final GetNotice getNotice =
            new GetNotice(notices, noticeId -> sizes, echoReader, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void returnsThePublishedNoticeWithItsBodyReadIntoBlocks() {
        Notice notice = new Notice(UUID.randomUUID(), "제목", "본문", false, NOW.minusSeconds(10));
        notices.save(notice);

        NoticeDetail detail = getNotice.byId(notice.id());

        assertThat(detail.notice()).isEqualTo(notice);
        assertThat(detail.blocks())
                .containsExactly(
                        new NoticeBlock.Paragraph(List.of(new NoticeSpan("본문|[https://img/a.jpg]", false, null))));
    }

    @Test
    void failsWhenTheIdDoesNotExist() {
        UUID missing = UUID.randomUUID();

        assertThatThrownBy(() -> getNotice.byId(missing))
                .isInstanceOf(NoticeNotFoundException.class)
                .hasMessageContaining(missing.toString());
    }

    @Test
    void failsWhenTheNoticeIsNotYetPublished() {
        Notice notYetPublished = new Notice(UUID.randomUUID(), "제목", "본문", false, NOW.plusSeconds(10));
        notices.save(notYetPublished);

        assertThatThrownBy(() -> getNotice.byId(notYetPublished.id())).isInstanceOf(NoticeNotFoundException.class);
    }
}
