package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;

/**
 * 읽기 전용 매핑이다. 저장은 유니크 키로 충돌을 판정해야 해서 JPA가 아니라 네이티브 upsert가 하고
 * ({@link CalendarSyncLinkJpaRepository#upsert}), 이 엔티티는 조회 결과를 도메인으로 옮기기만 한다.
 *
 * <p>{@code createdAt}/{@code updatedAt}은 매핑하지 않는다. DB가 채우는 감사 값이고 도메인이 쓰지
 * 않는다 — 매핑하면 쓰지도 않는 값을 매 조회마다 실어 나른다.
 *
 * <p>CALENDAR-TABLES-LEGACY: calendar_sync_links를 매핑한다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
 */
@Entity
@Table(name = "calendar_sync_links")
class CalendarSyncLinkEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "provider_key", nullable = false)
    private String providerKey;

    @Column(name = "connection_id")
    private UUID connectionId;

    @Column(name = "external_calendar_id")
    private String externalCalendarId;

    @Column(name = "external_event_id", nullable = false)
    private String externalEventId;

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    @Column(name = "remote_version", nullable = false)
    private String remoteVersion;

    @Column(name = "remote_updated_at")
    private Instant remoteUpdatedAt;

    @Column(name = "last_synced_at", nullable = false)
    private Instant lastSyncedAt;

    protected CalendarSyncLinkEntity() {}

    CalendarSyncLink toDomain() {
        return new CalendarSyncLink(
                id,
                userId,
                providerKey,
                connectionId,
                externalCalendarId,
                externalEventId,
                scheduleId,
                remoteVersion,
                remoteUpdatedAt,
                lastSyncedAt);
    }
}
