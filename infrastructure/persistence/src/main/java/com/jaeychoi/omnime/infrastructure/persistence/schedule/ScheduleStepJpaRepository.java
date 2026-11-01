package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleStepJpaRepository extends JpaRepository<ScheduleStepEntity, UUID> {

    List<ScheduleStepEntity> findAllByScheduleIdOrderBySortOrderAsc(UUID scheduleId);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ScheduleStepEntity s WHERE s.scheduleId = :scheduleId")
    void deleteAllForSchedule(@Param("scheduleId") UUID scheduleId);

    /** 그 일정의 하위 작업 칸을 트랜잭션이 끝날 때까지 잠근다. 메모 한도의 잠금({@code MemoJpaRepository})과 같은 꼴이다. */
    @Query(
            value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext('schedule-steps:' || :scheduleId))) locked",
            nativeQuery = true)
    Integer lockSchedule(@Param("scheduleId") String scheduleId);

    /** 순서 칸을 비켜 둔다 — 순서 유니크(일정, 순서)가 줄을 하나씩 고치는 도중에 걸리지 않게 음수로 옮긴다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ScheduleStepEntity s SET s.sortOrder = -1 - s.sortOrder WHERE s.scheduleId = :scheduleId")
    int stepAsideSortOrders(@Param("scheduleId") UUID scheduleId);

    /** 목록에서 빠진 줄을 지운다 — 그 줄의 체크는 외래 키(CASCADE)가 함께 지운다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ScheduleStepEntity s WHERE s.scheduleId = :scheduleId AND s.id NOT IN :kept")
    int deleteAllExcept(@Param("scheduleId") UUID scheduleId, @Param("kept") Collection<UUID> kept);
}
