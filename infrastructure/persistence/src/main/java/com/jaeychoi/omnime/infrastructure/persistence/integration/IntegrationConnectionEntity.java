package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAutomationMode;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 토큰은 암호문과 IV로만 이 테이블에 들어간다. 평문은 도메인 record 안에서만 존재한다 — 경계에서
 * 넣고 빼는 일은 {@link JpaIntegrationConnectionRepository}가 한다.
 */
@Entity
@Table(name = "integration_connections")
class IntegrationConnectionEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** 붙은 모임. 외래 키가 없다 — 완전 삭제된 모임의 연동은 해제 작업이 지울 때까지 남는다(마이그레이션 V20261005_1844). */
    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "provider_key", nullable = false)
    private String providerKey;

    @Column(name = "external_account_id", nullable = false)
    private String externalAccountId;

    @Column
    private String email;

    /** 사용자가 목록에서 이 연동을 알아볼 이름. 주지 않는 제공자도 있어 비어 있을 수 있다. */
    @Column(name = "account_label")
    private String accountLabel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IntegrationConnectionStatus status;

    /**
     * 잠근 토큰. <b>칸 하나에 열쇠 번호까지 들어 있다</b> — 예전에는 값과 iv가 칸 둘이었고 번호가
     * 없어, 어느 행이 옛 열쇠로 잠겼는지 알 방법이 없었다. 번호가 없으면 열쇠를 갈 수 없다.
     *
     * <p>타입이 {@link SealedText}인 것은 여기에 질의를 걸 수 없게 하려는 것이다. 토큰으로 행을 찾는
     * 일은 없지만, <b>없다는 사실을 타입이 말해 주는 편</b>이 주석보다 오래 간다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "access_token_enc")
    private SealedText accessToken;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "refresh_token_enc")
    private SealedText refreshToken;

    /** 비어 있으면 만료가 없는 토큰이다. 제공자가 수명을 주지 않는 경우이고, 오류가 아니다. */
    @Column(name = "access_token_expires_at")
    private OffsetDateTime accessTokenExpiresAt;

    @Column(name = "refresh_token_expires_at")
    private OffsetDateTime refreshTokenExpiresAt;

    @Column(name = "connected_at", nullable = false)
    private OffsetDateTime connectedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "automation_mode", nullable = false)
    private IntegrationAutomationMode automationMode;

    @Column(name = "disconnect_requested_at")
    private OffsetDateTime disconnectRequestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "disconnect_reason")
    private IntegrationDisconnectReason disconnectReason;

    protected IntegrationConnectionEntity() {}

    private IntegrationConnectionEntity(IntegrationConnection connection) {
        this.id = connection.id();
        this.userId = connection.userId();
        this.teamId = connection.teamId();
        this.providerKey = connection.providerKey();
        this.externalAccountId = connection.externalAccountId();
        this.email = connection.email();
        this.accountLabel = connection.accountLabel();
        this.status = connection.status();
        this.accessToken = SealedText.of(connection.accessToken());
        this.refreshToken = SealedText.of(connection.refreshToken());
        this.accessTokenExpiresAt = atUtc(connection.accessTokenExpiresAt());
        this.refreshTokenExpiresAt = atUtc(connection.refreshTokenExpiresAt());
        this.connectedAt = atUtc(connection.connectedAt());
        this.automationMode = connection.automationMode();
        this.disconnectRequestedAt = atUtc(connection.disconnectRequestedAt());
        this.disconnectReason = connection.disconnectReason();
    }

    static IntegrationConnectionEntity from(IntegrationConnection connection) {
        return new IntegrationConnectionEntity(connection);
    }

    IntegrationConnection toDomain() {
        return new IntegrationConnection(
                id,
                userId,
                teamId,
                providerKey,
                externalAccountId,
                email,
                accountLabel,
                status,
                SealedText.textOf(accessToken),
                SealedText.textOf(refreshToken),
                accessTokenExpiresAt == null ? null : accessTokenExpiresAt.toInstant(),
                refreshTokenExpiresAt == null ? null : refreshTokenExpiresAt.toInstant(),
                connectedAt.toInstant(),
                automationMode,
                disconnectRequestedAt == null ? null : disconnectRequestedAt.toInstant(),
                disconnectReason);
    }

    UUID id() {
        return id;
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
