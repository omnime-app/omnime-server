package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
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

    /**
     * <b>일정까지 조건에 넣는다.</b> 단계 id만으로 고치면 남의 단계를 번호만 알아내 건드릴 수 있다.
     * 0을 돌려주면 그 일정에 그런 단계가 없다는 뜻이다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ScheduleStepEntity s SET s.doneAt = :doneAt WHERE s.id = :stepId AND s.scheduleId = :scheduleId")
    int setDone(
            @Param("scheduleId") UUID scheduleId, @Param("stepId") UUID stepId, @Param("doneAt") OffsetDateTime doneAt);

    /** 그 일정의 하위 작업 칸을 트랜잭션이 끝날 때까지 잠근다. 메모 한도의 잠금({@code MemoJpaRepository})과 같은 꼴이다. */
    @Query(
            value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext('schedule-steps:' || :scheduleId))) locked",
            nativeQuery = true)
    Integer lockSchedule(@Param("scheduleId") String scheduleId);

    @Query(
            """
            SELECT s.scheduleId, COUNT(s), SUM(CASE WHEN s.doneAt IS NULL THEN 0 ELSE 1 END)
            FROM ScheduleStepEntity s
            WHERE s.scheduleId IN :scheduleIds
            GROUP BY s.scheduleId
            """)
    List<Object[]> findProgress(@Param("scheduleIds") Collection<UUID> scheduleIds);
}
