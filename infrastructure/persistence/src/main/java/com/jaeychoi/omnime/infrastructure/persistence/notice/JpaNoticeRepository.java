package com.jaeychoi.omnime.infrastructure.persistence.notice;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.jaeychoi.omnime.domain.notice.Notice;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.notice.NoticeSummary;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaNoticeRepository implements NoticeRepository {

    private final NoticeJpaRepository notices;

    @Override
    public PageResult<NoticeSummary> findPublished(PageRequest pageRequest, Instant now) {
        // 정렬은 페이지네이션과 함께 SQL이 담당한다(고정 DESC, 발행일 DESC). Pageable에 Sort를
        // 싣지 않아야 리포지터리 메서드 이름의 OrderBy가 그대로 적용된다.
        Pageable pageable = Pageable.ofSize(pageRequest.size()).withPage(pageRequest.page());
        Page<NoticeEntity> page =
                notices.findByPublishedAtLessThanEqualOrderByPinnedDescPublishedAtDesc(toOffsetDateTime(now), pageable);

        return new PageResult<>(
                page.getContent().stream().map(NoticeEntity::toSummary).toList(),
                pageRequest.page(),
                pageRequest.size(),
                page.getTotalElements());
    }

    @Override
    public Optional<Notice> findPublishedById(UUID id, Instant now) {
        return notices.findByIdAndPublishedAtLessThanEqual(id, toOffsetDateTime(now))
                .map(NoticeEntity::toDomain);
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
