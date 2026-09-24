package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleStepCheckJpaRepository extends JpaRepository<ScheduleStepCheckEntity, ScheduleStepCheckEntity.Key> {

    List<ScheduleStepCheckEntity> findAllByScheduleIdAndOccurrenceDate(UUID scheduleId, LocalDate occurrenceDate);

    List<ScheduleStepCheckEntity> findAllByScheduleId(UUID scheduleId);

    /** 여러 계열의 체크를 날짜 후보로 좁혀 읽는다. 어느 (계열, 날짜) 짝인지는 부르는 쪽이 거른다. */
    @Query(
            """
            SELECT c FROM ScheduleStepCheckEntity c
            WHERE c.scheduleId IN :scheduleIds AND c.occurrenceDate IN :dates
            """)
    List<ScheduleStepCheckEntity> findAmong(
            @Param("scheduleIds") Collection<UUID> scheduleIds, @Param("dates") Collection<LocalDate> dates);

    /** 이미 있으면 그대로다 — 체크한 때를 덮지 않는다. 두 번 눌러도 기본 키가 부딪히지 않는다. */
    @Transactional
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO schedule_step_checks (schedule_id, step_id, occurrence_date, done_at)
                    VALUES (:scheduleId, :stepId, :occurrenceDate, :doneAt)
                    ON CONFLICT (step_id, occurrence_date) DO NOTHING
                    """,
            nativeQuery = true)
    void upsert(
            @Param("scheduleId") UUID scheduleId,
            @Param("stepId") UUID stepId,
            @Param("occurrenceDate") LocalDate occurrenceDate,
            @Param("doneAt") Instant doneAt);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            DELETE FROM ScheduleStepCheckEntity c
            WHERE c.scheduleId = :scheduleId AND c.stepId = :stepId AND c.occurrenceDate = :occurrenceDate
            """)
    int deleteRow(
            @Param("scheduleId") UUID scheduleId,
            @Param("stepId") UUID stepId,
            @Param("occurrenceDate") LocalDate occurrenceDate);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ScheduleStepCheckEntity c WHERE c.scheduleId = :scheduleId")
    int deleteAllOf(@Param("scheduleId") UUID scheduleId);

    /** 목록에서 사라진 줄의 체크만 지운다. 남은 줄은 id를 물려받아 체크가 그대로 산다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ScheduleStepCheckEntity c WHERE c.scheduleId = :scheduleId AND c.stepId NOT IN :kept")
    int deleteAllExcept(@Param("scheduleId") UUID scheduleId, @Param("kept") Collection<UUID> kept);

    /** 계열 쪼개기: 날짜가 {@code fromDate}이거나 뒤인 체크를 새 계열의 짝 줄로 옮긴다. 키 칸을 바꾸므로 SQL이다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE schedule_step_checks SET schedule_id = :toSchedule, step_id = :toStep
                    WHERE schedule_id = :fromSchedule AND step_id = :fromStep AND occurrence_date >= :fromDate
                    """,
            nativeQuery = true)
    int moveFrom(
            @Param("fromSchedule") UUID fromSchedule,
            @Param("fromStep") UUID fromStep,
            @Param("fromDate") LocalDate fromDate,
            @Param("toSchedule") UUID toSchedule,
            @Param("toStep") UUID toStep);
}
