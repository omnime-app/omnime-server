package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountStatus;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 서버가 읽는 캘린더 연결({@code calendar_connections}, {@code reader = 'SERVER'}) 한 행 — 지금은 네이버 예약. 비밀번호는
 * 잠근 봉투로만 들어가고 평문은 도메인 record 안에서만 있다(연동 토큰과 같은 취급). 가져오는 캘린더의 주소·이름은
 * {@code calendar_connection_calendars}에 있어 어댑터가 함께 읽고 쓴다.
 *
 * <p>계정이 아닌 칸은 매핑하지 않는다 — {@code sync_claimed_until}(집기), {@code generation}·{@code disconnected_at}(끄기
 * 세대), {@code mark_secret}. 저장이 엔티티를 통째로 병합하므로 매핑하면 저장이 그 값들을 되돌린다. 조건부 UPDATE로만
 * 건드린다. {@code reader}·{@code direction}·{@code credential_kind}는 이 엔티티가 만드는 행에서 늘 같아 만들 때만 쓴다.
 */
@Entity
@Table(name = "calendar_connections")
class CalendarConnectionAccountEntity {

    static final String SERVER = "SERVER";

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "provider_key", nullable = false, updatable = false)
    private String providerKey;

    @Column(nullable = false, updatable = false)
    private String reader;

    @Column(nullable = false, updatable = false)
    private String direction;

    @Column(name = "credential_kind", updatable = false)
    private String credentialKind;

    @Column(name = "account_label")
    private String username;

    /** 잠근 비밀번호. 열쇠 번호가 값 안에 있다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "credential_enc")
    private SealedText password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CalendarAccountStatus status;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "other_event_count")
    private Integer otherCalendarEventCount;

    protected CalendarConnectionAccountEntity() {}

    CalendarConnectionAccountEntity(
            UUID id,
            UUID userId,
            String providerKey,
            String username,
            String password,
            CalendarAccountStatus status,
            Instant connectedAt,
            Instant lastSyncedAt,
            Integer otherCalendarEventCount) {
        this.id = id;
        this.userId = userId;
        this.providerKey = providerKey;
        this.reader = SERVER;
        this.direction = "IMPORT_ONLY";
        this.credentialKind = "APP_PASSWORD";
        this.username = username;
        this.password = SealedText.of(password);
        this.status = status;
        this.connectedAt = connectedAt;
        this.lastSyncedAt = lastSyncedAt;
        this.otherCalendarEventCount = otherCalendarEventCount;
    }

    UUID id() {
        return id;
    }

    UUID userId() {
        return userId;
    }

    String providerKey() {
        return providerKey;
    }

    String username() {
        return username;
    }

    String password() {
        return SealedText.textOf(password);
    }

    CalendarAccountStatus status() {
        return status;
    }

    Instant connectedAt() {
        return connectedAt;
    }

    Instant lastSyncedAt() {
        return lastSyncedAt;
    }

    Integer otherCalendarEventCount() {
        return otherCalendarEventCount;
    }
}
