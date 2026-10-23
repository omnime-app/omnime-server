package com.jaeychoi.omnime.domain.admin.notice.image;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class InMemoryNoticeImageRepository implements NoticeImageRepository {

    private final Map<UUID, NoticeImage> rows = new LinkedHashMap<>();
    private Instant now = Instant.parse("2026-10-23T00:00:00Z");

    /** 이 뒤로 넣는 행의 {@code createdAt}. 표의 {@code DEFAULT NOW()} 자리다. */
    public void createdAt(Instant instant) {
        now = instant;
    }

    public NoticeImage get(UUID id) {
        return rows.get(id);
    }

    public Collection<NoticeImage> all() {
        return rows.values();
    }

    @Override
    public void insert(NoticeImage image) {
        rows.put(image.id(), with(image, image.noticeId(), image.status(), now));
    }

    @Override
    public Optional<NoticeImage> markUploaded(UUID imageId) {
        NoticeImage image = rows.get(imageId);
        if (image == null) {
            return Optional.empty();
        }
        NoticeImage uploaded = with(image, image.noticeId(), NoticeImageStatus.UPLOADED, image.createdAt());
        rows.put(imageId, uploaded);
        return Optional.of(uploaded);
    }

    @Override
    public List<NoticeImage> findByUrls(Collection<String> urls) {
        return rows.values().stream()
                .filter(image -> urls.contains(image.url()))
                .toList();
    }

    @Override
    public void replaceLinks(UUID noticeId, Collection<UUID> imageIds) {
        Set<UUID> keep = new HashSet<>(imageIds);
        for (NoticeImage image : new ArrayList<>(rows.values())) {
            if (keep.contains(image.id())) {
                rows.put(image.id(), with(image, noticeId, image.status(), image.createdAt()));
            } else if (noticeId.equals(image.noticeId())) {
                rows.put(image.id(), with(image, null, image.status(), image.createdAt()));
            }
        }
    }

    @Override
    public List<NoticeImage> findUnlinkedCreatedBefore(Instant cutoff, int limit) {
        return rows.values().stream()
                .filter(image -> image.noticeId() == null && image.createdAt().isBefore(cutoff))
                .sorted(Comparator.comparing(NoticeImage::createdAt))
                .limit(limit)
                .toList();
    }

    @Override
    public boolean deleteIfUnlinked(UUID imageId) {
        NoticeImage image = rows.get(imageId);
        if (image == null || image.noticeId() != null) {
            return false;
        }
        rows.remove(imageId);
        return true;
    }

    private static NoticeImage with(NoticeImage image, UUID noticeId, NoticeImageStatus status, Instant createdAt) {
        return new NoticeImage(
                image.id(),
                noticeId,
                image.objectKey(),
                image.url(),
                image.mimeType(),
                image.sizeBytes(),
                image.width(),
                image.height(),
                status,
                image.uploadedBy(),
                createdAt);
    }
}
