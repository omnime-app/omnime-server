package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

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

    @Column(name = "access_token", nullable = false)
    private byte[] accessToken;

    @Column(name = "access_token_iv", nullable = false)
    private byte[] accessTokenIv;

    @Column(name = "refresh_token")
    private byte[] refreshToken;

    @Column(name = "refresh_token_iv")
    private byte[] refreshTokenIv;

    /** 비어 있으면 만료가 없는 토큰이다. 제공자가 수명을 주지 않는 경우이고, 오류가 아니다. */
    @Column(name = "access_token_expires_at")
    private OffsetDateTime accessTokenExpiresAt;

    @Column(name = "refresh_token_expires_at")
    private OffsetDateTime refreshTokenExpiresAt;

    @Column(name = "connected_at", nullable = false)
    private OffsetDateTime connectedAt;

    protected IntegrationConnectionEntity() {}

    private IntegrationConnectionEntity(IntegrationConnection connection, SecretCipher cipher) {
        this.id = connection.id();
        this.userId = connection.userId();
        this.providerKey = connection.providerKey();
        this.externalAccountId = connection.externalAccountId();
        this.email = connection.email();
        this.accountLabel = connection.accountLabel();
        this.status = connection.status();
        EncryptedSecret access = cipher.encrypt(connection.accessToken());
        this.accessToken = access.ciphertext();
        this.accessTokenIv = access.iv();
        if (connection.refreshToken() != null) {
            EncryptedSecret refresh = cipher.encrypt(connection.refreshToken());
            this.refreshToken = refresh.ciphertext();
            this.refreshTokenIv = refresh.iv();
        }
        this.accessTokenExpiresAt = atUtc(connection.accessTokenExpiresAt());
        this.refreshTokenExpiresAt = atUtc(connection.refreshTokenExpiresAt());
        this.connectedAt = atUtc(connection.connectedAt());
    }

    static IntegrationConnectionEntity from(IntegrationConnection connection, SecretCipher cipher) {
        return new IntegrationConnectionEntity(connection, cipher);
    }

    IntegrationConnection toDomain(SecretCipher cipher) {
        return new IntegrationConnection(
                id,
                userId,
                providerKey,
                externalAccountId,
                email,
                accountLabel,
                status,
                cipher.decrypt(new EncryptedSecret(accessTokenIv, accessToken)),
                refreshToken == null ? null : cipher.decrypt(new EncryptedSecret(refreshTokenIv, refreshToken)),
                accessTokenExpiresAt == null ? null : accessTokenExpiresAt.toInstant(),
                refreshTokenExpiresAt == null ? null : refreshTokenExpiresAt.toInstant(),
                connectedAt.toInstant());
    }

    UUID id() {
        return id;
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
