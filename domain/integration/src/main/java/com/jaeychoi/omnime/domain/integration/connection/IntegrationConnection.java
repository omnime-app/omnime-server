package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 사용자가 붙여 둔 외부 계정 하나와 그 계정을 대신할 수 있는 토큰들.
 *
 * <p>만료 시각은 토큰 응답의 값으로만 계산한다. 제공자가 "보통 14일"이라고 말해도 그 숫자를 여기에
 * 박지 않는다.
 *
 * <p>{@code accountLabel}은 사용자가 목록에서 이 연동을 알아볼 이름이다(Slack 워크스페이스 이름 등).
 * 주지 않는 제공자도 있으므로 비어 있을 수 있다.
 *
 * <p><b>연동은 모임에 붙는다.</b> {@code userId}는 연동한 사람(모임장)이고 {@code teamId}가 붙은 모임이다. 모임장만 붙이고
 * 모임장이 바뀌면 해제되므로 살아 있는 줄의 {@code userId}는 늘 그 모임의 모임장이다. {@code automationMode}는 연동마다 고른
 * 반영 방식이다. {@code disconnectRequestedAt}이 있으면 모임 수명 때문에 해제를 기다리는 줄이다 — 메시지를 받지 않고, 한도와
 * 목록에서 빠진다.
 *
 * <p>{@code accessTokenExpiresAt}은 비어 있을 수 있고, 그것은 <b>만료가 없는 토큰</b>이라는 뜻이다.
 * 만료가 없으면 갱신할 것도 없으므로 {@link #needsRefreshAt}이 언제나 거짓이고 상태는 CONNECTED로
 * 남는다.
 */
public record IntegrationConnection(
        UUID id,
        UUID userId,
        UUID teamId,
        String providerKey,
        String externalAccountId,
        String email,
        String accountLabel,
        IntegrationConnectionStatus status,
        String accessToken,
        String refreshToken,
        Instant accessTokenExpiresAt,
        Instant refreshTokenExpiresAt,
        Instant connectedAt,
        IntegrationAutomationMode automationMode,
        Instant disconnectRequestedAt,
        IntegrationDisconnectReason disconnectReason) {

    public IntegrationConnection {
        automationMode = automationMode == null ? IntegrationAutomationMode.MANUAL : automationMode;
        if ((disconnectRequestedAt == null) != (disconnectReason == null)) {
            throw new IllegalArgumentException("a disconnect request carries both its time and its reason");
        }
    }

    /** 모임장이 모임에 새로 붙인 연동. 반영 방식은 확인(MANUAL)으로 시작한다. */
    public static IntegrationConnection connect(
            UUID userId,
            UUID teamId,
            String providerKey,
            IntegrationIdentity identity,
            IntegrationTokens tokens,
            Instant now) {
        return new IntegrationConnection(
                UuidV7.generate(),
                userId,
                teamId,
                providerKey,
                identity.subject(),
                identity.email(),
                identity.label(),
                IntegrationConnectionStatus.CONNECTED,
                tokens.accessToken(),
                tokens.refreshToken(),
                tokens.accessTokenExpiresAt(now),
                tokens.refreshTokenExpiresAt(now),
                now,
                IntegrationAutomationMode.MANUAL,
                null,
                null);
    }

    /**
     * 갱신 응답을 반영한다. 새 리프레시 토큰이 왔으면 <b>바꿔 끼운다</b> — 회전을 무시하고 옛 토큰을
     * 들고 있으면 제공자가 그것을 무효로 본 순간 연동이 조용히 죽는다. 오지 않았으면 쓰던 것을
     * 그대로 두고 만료 시각도 건드리지 않는다.
     */
    public IntegrationConnection refreshedWith(IntegrationTokens tokens, Instant now) {
        return new IntegrationConnection(
                id,
                userId,
                teamId,
                providerKey,
                externalAccountId,
                email,
                accountLabel,
                IntegrationConnectionStatus.CONNECTED,
                tokens.accessToken(),
                tokens.hasRefreshToken() ? tokens.refreshToken() : refreshToken,
                tokens.accessTokenExpiresAt(now),
                tokens.hasRefreshToken() ? tokens.refreshTokenExpiresAt(now) : refreshTokenExpiresAt,
                connectedAt,
                automationMode,
                disconnectRequestedAt,
                disconnectReason);
    }

    /**
     * 같은 제공자에 다시 연결했다. 새 연결을 만들지 않고 있던 것을 갈아 끼운다 — 재동의가 필요해진
     * 연동을 사용자가 다시 이어 붙이는 경로이므로 id가 바뀌면 앱이 다른 연동으로 본다.
     */
    public IntegrationConnection reconnectedWith(IntegrationIdentity identity, IntegrationTokens tokens, Instant now) {
        return new IntegrationConnection(
                id,
                userId,
                teamId,
                providerKey,
                identity.subject(),
                identity.email(),
                identity.label(),
                IntegrationConnectionStatus.CONNECTED,
                tokens.accessToken(),
                tokens.refreshToken(),
                tokens.accessTokenExpiresAt(now),
                tokens.refreshTokenExpiresAt(now),
                now,
                automationMode,
                disconnectRequestedAt,
                disconnectReason);
    }

    /** 다시 연결해야 한다. 토큰은 버리지 않고 남겨 둔다 — 사용자에게 무엇이 끊겼는지 보여야 한다. */
    public IntegrationConnection needingReconsent() {
        return new IntegrationConnection(
                id,
                userId,
                teamId,
                providerKey,
                externalAccountId,
                email,
                accountLabel,
                IntegrationConnectionStatus.NEEDS_RECONSENT,
                accessToken,
                refreshToken,
                accessTokenExpiresAt,
                refreshTokenExpiresAt,
                connectedAt,
                automationMode,
                disconnectRequestedAt,
                disconnectReason);
    }

    /** 모임장이 반영 방식을 바꿨다. */
    public IntegrationConnection withAutomationMode(IntegrationAutomationMode mode) {
        return new IntegrationConnection(
                id,
                userId,
                teamId,
                providerKey,
                externalAccountId,
                email,
                accountLabel,
                status,
                accessToken,
                refreshToken,
                accessTokenExpiresAt,
                refreshTokenExpiresAt,
                connectedAt,
                mode,
                disconnectRequestedAt,
                disconnectReason);
    }

    /** 해제를 기다리는 줄인지. 그런 줄은 메시지를 받지 않고 한도·목록에서 빠진다. */
    public boolean disconnectRequested() {
        return disconnectRequestedAt != null;
    }

    /**
     * 지금 시점의 상태. 리프레시 토큰이 이미 만료됐으면 저장된 값이 무엇이든 재동의가 필요하다 —
     * 만료를 알아채려고 배치가 돌기를 기다리지 않는다.
     */
    public IntegrationConnectionStatus statusAt(Instant now) {
        boolean refreshTokenExpired = refreshTokenExpiresAt != null && !refreshTokenExpiresAt.isAfter(now);
        return status == IntegrationConnectionStatus.NEEDS_RECONSENT || refreshTokenExpired
                ? IntegrationConnectionStatus.NEEDS_RECONSENT
                : IntegrationConnectionStatus.CONNECTED;
    }

    /** 목록에 실어 보낼 형태. 저장된 상태 대신 지금 시점의 상태를 담는다. */
    public IntegrationConnection withEffectiveStatusAt(Instant now) {
        IntegrationConnectionStatus effective = statusAt(now);
        return effective == status ? this : needingReconsent();
    }

    public boolean hasRefreshToken() {
        return refreshToken != null && !refreshToken.isBlank();
    }

    /**
     * 만료 직전의 토큰으로 요청을 보내면 도착할 때쯤 죽어 있다. 여유를 두고 미리 갱신한다.
     *
     * <p>만료 시각이 없으면 갱신할 이유도 없다. 그런 토큰을 갱신 대상으로 보면 리프레시 토큰 없이
     * 제공자를 두들기게 되고, 그 실패가 멀쩡한 연동을 재동의 상태로 떨어뜨린다.
     */
    public boolean needsRefreshAt(Instant now, Duration leeway) {
        return accessTokenExpiresAt != null && !accessTokenExpiresAt.isAfter(now.plus(leeway));
    }
}
