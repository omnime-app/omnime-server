package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountStatus;
import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

/**
 * 가져오기 계정 한 행. 비밀번호는 암호문과 IV로만 이 테이블에 들어가고 평문은 도메인 record 안에서만
 * 존재한다 — 연동 토큰과 같은 취급이다.
 *
 * <p>{@code sync_claimed_until}은 매핑하지 않는다. 저장이 엔티티를 통째로 병합하므로 매핑하면 저장이
 * 집어 둔 표시를 지운다. 조건부 UPDATE로만 건드린다.
 */
@Entity
@Table(name = "calendar_import_accounts")
class CalendarImportAccountEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "provider_key", nullable = false)
    private String providerKey;

    @Column(nullable = false)
    private String username;

    @Column(nullable = false)
    private byte[] password;

    @Column(name = "password_iv", nullable = false)
    private byte[] passwordIv;

    @Column(name = "calendar_url", nullable = false)
    private String calendarUrl;

    @Column(name = "calendar_name", nullable = false)
    private String calendarName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CalendarAccountStatus status;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "other_calendar_event_count")
    private Integer otherCalendarEventCount;

    protected CalendarImportAccountEntity() {}

    private CalendarImportAccountEntity(CalendarAccount account, SecretCipher cipher) {
        this.id = account.id();
        this.userId = account.userId();
        this.providerKey = account.providerKey();
        this.username = account.username();
        EncryptedSecret encrypted = cipher.encrypt(account.password());
        this.password = encrypted.ciphertext();
        this.passwordIv = encrypted.iv();
        this.calendarUrl = account.calendarUrl();
        this.calendarName = account.calendarName();
        this.status = account.status();
        this.connectedAt = account.connectedAt();
        this.lastSyncedAt = account.lastSyncedAt();
        this.otherCalendarEventCount = account.otherCalendarEventCount();
    }

    static CalendarImportAccountEntity from(CalendarAccount account, SecretCipher cipher) {
        return new CalendarImportAccountEntity(account, cipher);
    }

    CalendarAccount toDomain(SecretCipher cipher) {
        return new CalendarAccount(
                id,
                userId,
                providerKey,
                username,
                cipher.decrypt(new EncryptedSecret(passwordIv, password)),
                calendarUrl,
                calendarName,
                status,
                connectedAt,
                lastSyncedAt,
                otherCalendarEventCount);
    }
}
