package com.jaeychoi.omnime.domain.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

class ListNoticesTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final InMemoryNoticeRepository notices = new InMemoryNoticeRepository();
    private final ListNotices listNotices = new ListNotices(notices, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void pinnedNoticesComeBeforeUnpinnedOnesRegardlessOfPublishDate() {
        notices.save(notice("오래된 일반 공지", false, NOW.minusSeconds(1000)));
        notices.save(notice("고정 공지", true, NOW.minusSeconds(2000)));
        notices.save(notice("최근 일반 공지", false, NOW.minusSeconds(100)));

        PageResult<NoticeSummary> result = listNotices.list(new PageRequest(0, 20));

        assertThat(result.content()).extracting(NoticeSummary::title).containsExactly("고정 공지", "최근 일반 공지", "오래된 일반 공지");
    }

    @Test
    void notYetPublishedNoticesAreExcludedFromTheList() {
        notices.save(notice("공개된 공지", false, NOW.minusSeconds(10)));
        notices.save(notice("예정된 공지", false, NOW.plusSeconds(10)));

        PageResult<NoticeSummary> result = listNotices.list(new PageRequest(0, 20));

        assertThat(result.content()).extracting(NoticeSummary::title).containsExactly("공개된 공지");
        assertThat(result.totalElements()).isEqualTo(1);
    }

    @Test
    void listContentNeverIncludesTheBody() {
        notices.save(notice("공개된 공지", false, NOW.minusSeconds(10)));

        PageResult<NoticeSummary> result = listNotices.list(new PageRequest(0, 20));

        assertThat(result.content()).hasOnlyElementsOfType(NoticeSummary.class);
    }

    @Test
    void pageResponseCarriesPagingInfoAndSlicesTheSortedResult() {
        for (int i = 0; i < 5; i++) {
            notices.save(notice("공지 " + i, false, NOW.minusSeconds(i)));
        }

        PageResult<NoticeSummary> result = listNotices.list(new PageRequest(1, 2));

        assertThat(result.content()).hasSize(2);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.totalElements()).isEqualTo(5);
    }

    private static Notice notice(String title, boolean pinned, Instant publishedAt) {
        return new Notice(UUID.randomUUID(), title, "본문", pinned, publishedAt);
    }
}
