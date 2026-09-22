package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleStepJpaRepository extends JpaRepository<ScheduleStepEntity, UUID> {

    List<ScheduleStepEntity> findAllByScheduleIdOrderBySortOrderAsc(UUID scheduleId);

    /**
     * 아직 잠기지 않은 행. 백필이 이것으로 훑는다.
     *
     * <p><b>페이지가 아니라 {@code Limit}이다.</b> 채운 행은 다음 조회의 조건에서 빠지므로 자리가
     * 계속 앞으로 당겨진다 — offset을 쓰면 채운 만큼 건너뛰어 절반이 남는다.
     */
    List<ScheduleStepEntity> findAllByTitleEncIsNull(Limit limit);

    /**
     * 아직 잠기지 않은 행 수. <b>평문 칸을 지워도 되는지</b>를 이 값으로 판단한다 — 0이 되기 전에
     * 지우면 그 행의 제목이 사라진다.
     */
    long countByTitleEncIsNull();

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
    int setDone(@Param("scheduleId") UUID scheduleId, @Param("stepId") UUID stepId, @Param("doneAt") Instant doneAt);

    @Query(
            """
            SELECT s.scheduleId, COUNT(s), SUM(CASE WHEN s.doneAt IS NULL THEN 0 ELSE 1 END)
            FROM ScheduleStepEntity s
            WHERE s.scheduleId IN :scheduleIds
            GROUP BY s.scheduleId
            """)
    List<Object[]> findProgress(@Param("scheduleIds") Collection<UUID> scheduleIds);
}
