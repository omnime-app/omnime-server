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

// CALENDAR-TABLES-LEGACY: calendar_import_accounts·calendar_import_skipped_events를 읽고 쓴다 — A2에서 새 캘린더 표로 옮기고 B에서
// 지운다(calendar-tables-redesign-2026-10-26).
interface CalendarImportAccountJpaRepository extends JpaRepository<CalendarImportAccountEntity, UUID> {

    Optional<CalendarImportAccountEntity> findByUserIdAndProviderKey(UUID userId, String providerKey);

    /** 한 번도 맞추지 않은 것이 먼저다. 부분 인덱스 {@code idx_calendar_import_accounts_due}를 탄다. */
    @Query(
            """
            select account from CalendarImportAccountEntity account
             where account.status = com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountStatus.CONNECTED
               and (account.lastSyncedAt is null or account.lastSyncedAt < :syncedBefore)
             order by account.lastSyncedAt asc nulls first, account.id asc
            """)
    List<CalendarImportAccountEntity> findDue(@Param("syncedBefore") Instant syncedBefore, Pageable page);

    /** 비어 있거나 이미 지난 표시만 덮는다. 0행이면 남이 집고 있다. */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE calendar_import_accounts SET sync_claimed_until = :until
                     WHERE id = :id AND (sync_claimed_until IS NULL OR sync_claimed_until <= :now)
                    """,
            nativeQuery = true)
    int claim(@Param("id") UUID id, @Param("now") Instant now, @Param("until") Instant until);

    @Modifying
    @Query(value = "UPDATE calendar_import_accounts SET sync_claimed_until = NULL WHERE id = :id", nativeQuery = true)
    int release(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE calendar_import_accounts
                       SET last_synced_at = :syncedAt, status = 'CONNECTED', updated_at = NOW()
                     WHERE id = :id
                    """,
            nativeQuery = true)
    int markSynced(@Param("id") UUID id, @Param("syncedAt") Instant syncedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE calendar_import_accounts SET status = 'NEEDS_RECONNECT', updated_at = NOW()
                     WHERE id = :id
                    """,
            nativeQuery = true)
    int markNeedsReconnect(@Param("id") UUID id);

    @Query(
            value =
                    "SELECT external_event_id, remote_version FROM calendar_import_skipped_events WHERE account_id = :id",
            nativeQuery = true)
    List<Object[]> findSkippedEvents(@Param("id") UUID accountId);

    @Modifying
    @Query(value = "DELETE FROM calendar_import_skipped_events WHERE account_id = :id", nativeQuery = true)
    int deleteSkippedEvents(@Param("id") UUID accountId);

    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO calendar_import_skipped_events (account_id, external_event_id, remote_version)
                    VALUES (:id, :eventId, :version)
                    """,
            nativeQuery = true)
    int insertSkippedEvent(
            @Param("id") UUID accountId, @Param("eventId") String eventId, @Param("version") String version);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarImportAccountEntity account where account.id = :id")
    int deleteRow(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarImportAccountEntity account where account.userId = :userId")
    int deleteAllByUserIdRows(@Param("userId") UUID userId);
}
