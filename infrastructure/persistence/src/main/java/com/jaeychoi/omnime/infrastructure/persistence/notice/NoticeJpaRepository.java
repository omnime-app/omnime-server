package com.jaeychoi.omnime.infrastructure.persistence.notice;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface NoticeJpaRepository extends JpaRepository<NoticeEntity, UUID> {

    Page<NoticeEntity> findByPublishedAtLessThanEqualOrderByPinnedDescPublishedAtDesc(
            OffsetDateTime now, Pageable pageable);

    Optional<NoticeEntity> findByIdAndPublishedAtLessThanEqual(UUID id, OffsetDateTime now);
}
