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

interface ScheduleCompletionJpaRepository
        extends JpaRepository<ScheduleCompletionEntity, ScheduleCompletionEntity.Key> {

    /**
     * 이미 있으면 아무 일도 하지 않는다. JPA의 {@code save}는 읽고 쓰므로 그 사이에 같은 요청이 한 번 더
     * 오면 기본키가 부딪힌다 — 체크는 손가락이 두 번 닿기 쉬운 자리라 경합 자체를 없앤다.
     */
    @Transactional
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO schedule_completions (schedule_id, occurred_on, completed_at)
                    VALUES (:scheduleId, :occurredOn, :completedAt)
                    ON CONFLICT (schedule_id, occurred_on) DO NOTHING
                    """,
            nativeQuery = true)
    void upsert(
            @Param("scheduleId") UUID scheduleId,
            @Param("occurredOn") LocalDate occurredOn,
            @Param("completedAt") Instant completedAt);

    /** 없어도 0을 돌려줄 뿐 실패가 아니다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ScheduleCompletionEntity c WHERE c.scheduleId = :scheduleId AND c.occurredOn = :occurredOn")
    int deleteRow(@Param("scheduleId") UUID scheduleId, @Param("occurredOn") LocalDate occurredOn);

    @Query(
            """
            SELECT c.scheduleId, c.occurredOn
            FROM ScheduleCompletionEntity c
            WHERE c.scheduleId IN :scheduleIds AND c.occurredOn BETWEEN :from AND :to
            ORDER BY c.occurredOn
            """)
    List<Object[]> findInRange(
            @Param("scheduleIds") Collection<UUID> scheduleIds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    @Query(
            """
            SELECT c.occurredOn
            FROM ScheduleCompletionEntity c
            WHERE c.scheduleId = :scheduleId AND c.occurredOn >= :from
            ORDER BY c.occurredOn
            """)
    List<LocalDate> findSince(@Param("scheduleId") UUID scheduleId, @Param("from") LocalDate from);

    long countByScheduleId(UUID scheduleId);

    /** 완료 기록이 하나라도 있는 일정. {@code (schedule_id, occurred_on)} 기본 키의 앞 칸을 그대로 탄다. */
    @Query("SELECT DISTINCT c.scheduleId FROM ScheduleCompletionEntity c WHERE c.scheduleId IN :scheduleIds")
    List<UUID> findCompletedAmong(@Param("scheduleIds") Collection<UUID> scheduleIds);

    /**
     * 날짜가 {@code fromDate}이거나 그 뒤인 완료 기록을 다른 일정으로 옮긴다("이 일정부터 앞으로 전부" — 그 회차들은 새
     * 계열의 것이 된다). 키 칸을 바꾸는 일이라 SQL로 한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE schedule_completions SET schedule_id = :to
                    WHERE schedule_id = :from AND occurred_on >= :fromDate
                    """,
            nativeQuery = true)
    int moveFrom(@Param("from") UUID from, @Param("fromDate") LocalDate fromDate, @Param("to") UUID to);
}
