package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleOccurrenceOverrideJpaRepository
        extends JpaRepository<ScheduleOccurrenceOverrideEntity, ScheduleOccurrenceOverrideEntity.Key> {

    /** 여러 계열의 예외를 조회 하나로. 기본 키의 앞 칸(schedule_id)을 그대로 탄다. */
    @Query(
            """
            SELECT o FROM ScheduleOccurrenceOverrideEntity o
            WHERE o.scheduleId IN :scheduleIds
            ORDER BY o.scheduleId, o.occurrenceDate
            """)
    List<ScheduleOccurrenceOverrideEntity> findAllOf(@Param("scheduleIds") Collection<UUID> scheduleIds);

    /** 없어도 0을 돌려줄 뿐 실패가 아니다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            DELETE FROM ScheduleOccurrenceOverrideEntity o
            WHERE o.scheduleId = :scheduleId AND o.occurrenceDate = :occurrenceDate
            """)
    int deleteRow(@Param("scheduleId") UUID scheduleId, @Param("occurrenceDate") LocalDate occurrenceDate);

    /**
     * 원래 날짜가 {@code from}이거나 그 뒤인 예외를 다른 계열로 옮긴다("이 일정부터 앞으로 전부"). 키 칸을 바꾸는 일이라
     * JPQL이 아니라 SQL로 한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE schedule_occurrence_overrides SET schedule_id = :to, updated_at = now()
                    WHERE schedule_id = :from AND occurrence_date >= :fromDate
                    """,
            nativeQuery = true)
    int moveFrom(@Param("from") UUID from, @Param("fromDate") LocalDate fromDate, @Param("to") UUID to);
}
