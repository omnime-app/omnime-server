package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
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

    /** 남길 오프셋만 두고 나머지를 지운다. 남길 것이 없으면 {@link #deleteByScheduleId}를 쓴다. */
    @Modifying
    @Query("DELETE FROM ScheduleReminderEntity r WHERE r.scheduleId = :scheduleId AND r.minutesBefore NOT IN :keep")
    void deleteByScheduleIdAndMinutesBeforeNotIn(
            @Param("scheduleId") UUID scheduleId, @Param("keep") Collection<Integer> keep);

    /**
     * 없을 때만 넣는다. <b>이 슬라이스에서 유일하게 남는 경합 지점이라 판정을 DB에 맡긴다</b> —
     * 같은 알림을 두 기기가 동시에 켜면 둘 다 "아직 없다"를 보고 둘 다 넣으려 하는데, 그것은 사용자
     * 눈에 아무 충돌도 아니다(원하는 결과가 같다). {@code ON CONFLICT DO NOTHING}이면 둘 다 성공하고
     * 결과도 하나다.
     *
     * <p>JPQL에는 insert가 없어 네이티브로 적는다. 충돌 판정에 쓰는 것은 V9가 만든
     * {@code (schedule_id, minutes_before)} 유니크 제약이다.
     */
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO schedule_reminders (id, schedule_id, minutes_before)
                    VALUES (:id, :scheduleId, :minutesBefore)
                    ON CONFLICT (schedule_id, minutes_before) DO NOTHING
                    """,
            nativeQuery = true)
    void insertIfAbsent(
            @Param("id") UUID id, @Param("scheduleId") UUID scheduleId, @Param("minutesBefore") int minutesBefore);
}
