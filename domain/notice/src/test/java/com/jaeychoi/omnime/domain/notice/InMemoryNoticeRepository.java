package com.jaeychoi.omnime.domain.notice;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 테스트 전용 인메모리 구현.
 *
 * <p>실제 어댑터({@code infrastructure:persistence})가 SQL로 지켜야 할 계약 — 발행되지 않은 공지 제외,
 * 고정(pinned) 우선·발행일 최신순 정렬, 페이지 슬라이싱 — 을 그대로 흉내낸다. 목 프레임워크 대신 이
 * 작은 구현으로 유스케이스를 끝까지 검증한다.
 */
final class InMemoryNoticeRepository implements NoticeRepository {

    private final List<Notice> stored = new ArrayList<>();

    void save(Notice notice) {
        stored.add(notice);
    }

    @Override
    public PageResult<NoticeSummary> findPublished(PageRequest pageRequest, Instant now) {
        List<NoticeSummary> sorted = stored.stream()
                .filter(notice -> !notice.publishedAt().isAfter(now))
                .sorted(Comparator.comparing(Notice::pinned)
                        .reversed()
                        .thenComparing(Comparator.comparing(Notice::publishedAt).reversed()))
                .map(InMemoryNoticeRepository::toSummary)
                .toList();

        int fromIndex = Math.min(pageRequest.page() * pageRequest.size(), sorted.size());
        int toIndex = Math.min(fromIndex + pageRequest.size(), sorted.size());

        return new PageResult<>(
                sorted.subList(fromIndex, toIndex), pageRequest.page(), pageRequest.size(), sorted.size());
    }

    @Override
    public Optional<Notice> findPublishedById(UUID id, Instant now) {
        return stored.stream()
                .filter(notice -> notice.id().equals(id))
                .filter(notice -> !notice.publishedAt().isAfter(now))
                .findFirst();
    }

    private static NoticeSummary toSummary(Notice notice) {
        return new NoticeSummary(notice.id(), notice.title(), notice.pinned(), notice.publishedAt());
    }
}
