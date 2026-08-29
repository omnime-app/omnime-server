package com.jaeychoi.omnime.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ScheduleJpaRepository extends JpaRepository<ScheduleEntity, UUID> {

    Optional<ScheduleEntity> findByIdAndUserId(UUID id, UUID userId);

    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId AND COALESCE(s.endAt, s.startAt) > :anchor
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findFromAnchor(
            @Param("userId") UUID userId, @Param("anchor") OffsetDateTime anchor, Pageable pageable);

    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND COALESCE(s.endAt, s.startAt) > :anchor
              AND (s.startAt > :cursorStartAt OR (s.startAt = :cursorStartAt AND s.id > :cursorId))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findAfterCursor(
            @Param("userId") UUID userId,
            @Param("anchor") OffsetDateTime anchor,
            @Param("cursorStartAt") OffsetDateTime cursorStartAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    /**
     * 겹치는 단일 일정과, 기간 안에 회차가 남아 있는 반복 계열을 함께 반환한다. 반복 계열은 첫 회차가
     * 기간보다 앞서도 포함해야 해서 겹침 조건만으로는 걸러진다.
     */
    @Query(
            """
            SELECT s FROM ScheduleEntity s
            WHERE s.userId = :userId
              AND ((s.startAt < :to AND COALESCE(s.endAt, s.startAt) > :from)
                   OR (s.recurrenceRule IS NOT NULL
                       AND s.recurrenceRule <> 'NONE'
                       AND s.startAt <= :to
                       AND (s.recurrenceEndAt IS NULL OR s.recurrenceEndAt >= :from)))
            ORDER BY s.startAt ASC, s.id ASC
            """)
    List<ScheduleEntity> findOverlapping(
            @Param("userId") UUID userId, @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);
}
