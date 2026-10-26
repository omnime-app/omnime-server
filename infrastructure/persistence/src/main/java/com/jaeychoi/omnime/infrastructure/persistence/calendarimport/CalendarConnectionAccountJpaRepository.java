package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 서버가 읽는 캘린더 연결만 다룬다. 같은 표의 기기 연동 행(아이폰)은 이 리포지토리가 보지 않는다. */
interface CalendarConnectionAccountJpaRepository extends JpaRepository<CalendarConnectionAccountEntity, UUID> {

    @Query(
            """
            select account from CalendarConnectionAccountEntity account
             where account.userId = :userId and account.providerKey = :providerKey and account.reader = 'SERVER'
            """)
    Optional<CalendarConnectionAccountEntity> findServer(
            @Param("userId") UUID userId, @Param("providerKey") String providerKey);

    @Query(
            "select account from CalendarConnectionAccountEntity account where account.id = :id and account.reader = 'SERVER'")
    Optional<CalendarConnectionAccountEntity> findServerById(@Param("id") UUID id);

    /** 한 번도 맞추지 않은 것이 먼저다. 부분 인덱스 {@code idx_calendar_connections_due}를 탄다. */
    @Query(
            """
            select account from CalendarConnectionAccountEntity account
             where account.reader = 'SERVER'
               and account.status = com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountStatus.CONNECTED
               and (account.lastSyncedAt is null or account.lastSyncedAt < :syncedBefore)
             order by account.lastSyncedAt asc nulls first, account.id asc
            """)
    List<CalendarConnectionAccountEntity> findDue(@Param("syncedBefore") Instant syncedBefore, Pageable page);

    /** 비어 있거나 이미 지난 표시만 덮는다. 0행이면 남이 집고 있다. */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE calendar_connections SET sync_claimed_until = :until
                     WHERE id = :id AND reader = 'SERVER'
                       AND (sync_claimed_until IS NULL OR sync_claimed_until <= :now)
                    """,
            nativeQuery = true)
    int claim(@Param("id") UUID id, @Param("now") Instant now, @Param("until") Instant until);

    @Modifying
    @Query(
            value = "UPDATE calendar_connections SET sync_claimed_until = NULL WHERE id = :id AND reader = 'SERVER'",
            nativeQuery = true)
    int release(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE calendar_connections
                       SET last_synced_at = :syncedAt, status = 'CONNECTED', updated_at = NOW()
                     WHERE id = :id AND reader = 'SERVER'
                    """,
            nativeQuery = true)
    int markSynced(@Param("id") UUID id, @Param("syncedAt") Instant syncedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE calendar_connections SET status = 'NEEDS_RECONNECT', updated_at = NOW()
                     WHERE id = :id AND reader = 'SERVER'
                    """,
            nativeQuery = true)
    int markNeedsReconnect(@Param("id") UUID id);

    /** 연결을 지우면 캘린더·이음(건너뛴 예약 포함)은 외래 키가 함께 지운다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarConnectionAccountEntity account where account.id = :id and account.reader = 'SERVER'")
    int deleteServer(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "delete from CalendarConnectionAccountEntity account where account.userId = :userId and account.reader = 'SERVER'")
    int deleteAllServerByUserId(@Param("userId") UUID userId);
}
