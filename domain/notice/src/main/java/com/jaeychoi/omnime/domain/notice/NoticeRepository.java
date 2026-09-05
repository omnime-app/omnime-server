package com.jaeychoi.omnime.domain.notice;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

public interface NoticeRepository {

    /** 발행된({@code publishedAt <= now}) 공지만, 고정(pinned) 우선·발행일 최신순으로 반환한다. */
    PageResult<NoticeSummary> findPublished(PageRequest pageRequest, Instant now);

    /** 발행된 공지만 대상으로 한다. 아직 발행되지 않았거나 없는 id면 빈 값이다. */
    Optional<Notice> findPublishedById(UUID id, Instant now);
}
