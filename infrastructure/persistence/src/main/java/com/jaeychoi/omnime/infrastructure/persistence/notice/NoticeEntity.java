package com.jaeychoi.omnime.infrastructure.persistence.notice;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.notice.Notice;
import com.jaeychoi.omnime.domain.notice.NoticeSummary;

/** 읽기 전용. 등록/수정 API는 범위 밖이라 도메인 모델에서 엔티티로 되짚는 {@code from(...)}이 없다. */
@Entity
@Table(name = "notices")
class NoticeEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    @Column(nullable = false)
    private boolean pinned;

    @Column(name = "published_at", nullable = false)
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected NoticeEntity() {}

    Notice toDomain() {
        return new Notice(id, title, content, pinned, publishedAt.toInstant());
    }

    NoticeSummary toSummary() {
        return new NoticeSummary(id, title, pinned, publishedAt.toInstant());
    }
}
