package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface CourseStopJpaRepository extends JpaRepository<CourseStopEntity, UUID> {

    /** 차례: 날 → 시각(없으면 뒤) → 적은 때 → id. 앱의 타임라인이 같은 차례를 쓴다. */
    String ORDER = " ORDER BY c.day, CASE WHEN c.atTime IS NULL THEN 1 ELSE 0 END, c.atTime, c.createdAt, c.id";

    @Query("SELECT c FROM CourseStopEntity c WHERE c.scheduleId = :scheduleId" + ORDER)
    List<CourseStopEntity> findAllOf(@Param("scheduleId") UUID scheduleId);

    @Query("SELECT c FROM CourseStopEntity c WHERE c.scheduleId IN :scheduleIds" + ORDER)
    List<CourseStopEntity> findAllOf(@Param("scheduleIds") Collection<UUID> scheduleIds);

    int countByScheduleId(UUID scheduleId);

    Optional<CourseStopEntity> findByIdAndScheduleId(UUID id, UUID scheduleId);

    /** 일정까지 조건에 넣는다 — 줄 id만으로 지우면 남의 코스를 번호만 알아내 지울 수 있다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM CourseStopEntity c WHERE c.id = :id AND c.scheduleId = :scheduleId")
    int deleteOne(@Param("scheduleId") UUID scheduleId, @Param("id") UUID id);

    /**
     * JPQL에는 날짜 더하기가 없어 SQL로 쓴다. 일정을 저장하는 트랜잭션 한가운데서 불리므로 영속 문맥을 비우지 않는다 — 비우면
     * 그 트랜잭션이 들고 있던 일정 엔티티가 떨어져 나간다. 이 트랜잭션은 코스 엔티티를 읽어 두지 않는다.
     */
    @Transactional
    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    "UPDATE schedule_course_stops SET day = day + CAST(:days AS INTEGER) WHERE schedule_id = :scheduleId",
            nativeQuery = true)
    int shiftDays(@Param("scheduleId") UUID scheduleId, @Param("days") long days);
}
