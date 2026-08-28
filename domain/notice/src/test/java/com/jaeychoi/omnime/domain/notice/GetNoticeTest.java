package com.jaeychoi.omnime.domain.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GetNoticeTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final InMemoryNoticeRepository notices = new InMemoryNoticeRepository();
    private final GetNotice getNotice = new GetNotice(notices, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void returnsThePublishedNoticeWithItsContent() {
        Notice notice = new Notice(UUID.randomUUID(), "제목", "본문", false, NOW.minusSeconds(10));
        notices.save(notice);

        assertThat(getNotice.byId(notice.id())).isEqualTo(notice);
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
