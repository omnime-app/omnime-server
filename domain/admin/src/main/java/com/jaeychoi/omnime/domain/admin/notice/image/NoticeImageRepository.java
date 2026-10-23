package com.jaeychoi.omnime.domain.admin.notice.image;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NoticeImageRepository {

    void insert(NoticeImage image);

    /** 없는 id면 빈 값이다. 이미 {@code UPLOADED}여도 그대로 돌려준다 — 알림을 두 번 보내도 같은 답이다. */
    Optional<NoticeImage> markUploaded(UUID imageId);

    List<NoticeImage> findByUrls(Collection<String> urls);

    /**
     * 이 공지의 사진을 {@code imageIds}로 맞춘다. 들어 있는 것은 묶고, 이 공지에 묶여 있었는데 빠진 것은 묶음을 푼다(정리 작업이
     * 나중에 지운다).
     */
    void replaceLinks(UUID noticeId, Collection<UUID> imageIds);

    /** 어느 공지에도 묶이지 않은 채 {@code cutoff} 전에 올린 사진. 오래된 것부터 {@code limit}개. */
    List<NoticeImage> findUnlinkedCreatedBefore(Instant cutoff, int limit);

    /** 묶이지 않은 것만 지운다. 그 사이 다시 묶였으면 지우지 않고 {@code false}다. */
    boolean deleteIfUnlinked(UUID imageId);
}
