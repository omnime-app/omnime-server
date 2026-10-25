package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// CALENDAR-TABLES-LEGACY: calendar_sync_links를 읽고 쓴다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
interface CalendarSyncLinkJpaRepository extends JpaRepository<CalendarSyncLinkEntity, UUID> {

    List<CalendarSyncLinkEntity> findByUserIdAndProviderKeyOrderByExternalEventIdAsc(UUID userId, String providerKey);

    /**
     * 읽고 나서 넣는 것으로는 부족하다. 이 대응표를 서버로 옮기는 이유가 같은 계정의 여러 기기이고,
     * 두 기기가 같은 순간에 같은 외부 일정을 올리면 읽기와 쓰기 사이에서 둘 다 "없음"을 보고 둘 다
     * 넣는다. 충돌 판정은 유니크 제약에 맡긴다.
     *
     * <p>{@code id}는 새 행일 때만 쓰인다. 충돌하면 저장된 id가 그대로 남는다 — 앱이 들고 있던 id가
     * 동기화 한 번에 바뀌면 지울 대상을 가리킬 수 없다. {@code user_id}와 {@code external_event_id}도
     * 갱신하지 않는다. 그 둘이 링크의 정체성이고, 바뀐다면 그것은 같은 링크가 아니다.
     *
     * <p>파라미터에 CAST를 붙이는 이유는 NULL 때문이다. 세 컬럼이 nullable이고, 타입을 알 수 없는
     * NULL을 그대로 보내면 PostgreSQL이 파라미터 타입을 결정하지 못해 거절한다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO calendar_sync_links (
                        id, user_id, provider_key, connection_id, external_calendar_id,
                        external_event_id, schedule_id, remote_version, remote_updated_at, last_synced_at)
                    VALUES (
                        CAST(:id AS uuid), CAST(:userId AS uuid), :providerKey, CAST(:connectionId AS uuid),
                        CAST(:externalCalendarId AS varchar), :externalEventId, CAST(:scheduleId AS uuid),
                        :remoteVersion, CAST(:remoteUpdatedAt AS timestamptz), CAST(:lastSyncedAt AS timestamptz))
                    ON CONFLICT (user_id, provider_key, external_event_id) DO UPDATE SET
                        connection_id = EXCLUDED.connection_id,
                        external_calendar_id = EXCLUDED.external_calendar_id,
                        schedule_id = EXCLUDED.schedule_id,
                        remote_version = EXCLUDED.remote_version,
                        remote_updated_at = EXCLUDED.remote_updated_at,
                        last_synced_at = EXCLUDED.last_synced_at,
                        updated_at = NOW()
                    """,
            nativeQuery = true)
    void upsert(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("providerKey") String providerKey,
            @Param("connectionId") UUID connectionId,
            @Param("externalCalendarId") String externalCalendarId,
            @Param("externalEventId") String externalEventId,
            @Param("scheduleId") UUID scheduleId,
            @Param("remoteVersion") String remoteVersion,
            @Param("remoteUpdatedAt") Instant remoteUpdatedAt,
            @Param("lastSyncedAt") Instant lastSyncedAt);

    /**
     * 한 문장으로 지운다. 파생 삭제({@code deleteByUserIdAndIdIn})는 행마다 골라 읽고 지워서 왕복이
     * 는다. {@code user_id} 조건이 남의 링크를 걸러 내므로 id만으로 지우지 않는다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarSyncLinkEntity link where link.userId = :userId and link.id in :ids")
    void deleteAllByUserIdAndIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarSyncLinkEntity link where link.userId = :userId and link.providerKey = :providerKey")
    void deleteAllByUserIdAndProviderKey(@Param("userId") UUID userId, @Param("providerKey") String providerKey);

    /** 탈퇴 정리. 고를 id가 없으므로 사용자 전체를 한 문장으로 지운다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarSyncLinkEntity link where link.userId = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);
}
