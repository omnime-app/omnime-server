package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ScheduleReminderJpaRepository extends JpaRepository<ScheduleReminderEntity, UUID> {

    List<ScheduleReminderEntity> findByScheduleId(UUID scheduleId);

    List<ScheduleReminderEntity> findByScheduleIdIn(List<UUID> scheduleIds);

    /**
     * 파생 삭제 대신 벌크 삭제 쿼리를 쓴다. 파생 삭제는 영속성 컨텍스트에 제거를 예약할 뿐이라 같은
     * 트랜잭션에서 곧바로 새 알림을 insert하면 flush 순서에 따라 유니크 제약({@code schedule_id,
     * minutes_before})과 충돌할 수 있다.
     */
    @Modifying
    @Query("DELETE FROM ScheduleReminderEntity r WHERE r.scheduleId = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") UUID scheduleId);
}
