package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;

/**
 * 읽기 전용 매핑이다. 저장은 계정당 한 행이라는 제약으로 충돌을 판정해야 해서 JPA가 아니라 네이티브
 * upsert가 하고({@link CalendarSyncIdentityJpaRepository#insertIfAbsent}), 이 엔티티는 조회 결과를
 * 도메인으로 옮기기만 한다.
 *
 * <p>{@code createdAt}/{@code updatedAt}은 매핑하지 않는다. DB가 채우는 감사 값이고 도메인이 쓰지
 * 않는다.
 *
 * <p>CALENDAR-TABLES-LEGACY: calendar_sync_identities를 매핑한다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
 */
@Entity
@Table(name = "calendar_sync_identities")
class CalendarSyncIdentityEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "secret", nullable = false)
    private String secret;

    protected CalendarSyncIdentityEntity() {}

    CalendarSyncIdentity toDomain() {
        return new CalendarSyncIdentity(userId, secret);
    }
}
