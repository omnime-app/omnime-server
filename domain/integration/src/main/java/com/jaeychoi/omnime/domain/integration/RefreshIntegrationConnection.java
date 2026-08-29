package com.jaeychoi.omnime.domain.integration;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 액세스 토큰이 죽기 전에 갈아 끼운다.
 *
 * <p>실패를 두 종류로 나눈다. 제공자가 리프레시 토큰 자체를 거절하면({@link
 * IntegrationRefreshRejectedException}) 다시 시도해도 같은 답이므로 연동을 {@code NEEDS_RECONSENT}로
 * 내리고 사용자에게 보여 준다. 타임아웃이나 5xx 같은 일시적 실패는 상태를 건드리지 않고 그대로
 * 올린다 — 제공자가 잠깐 흔들렸을 뿐인데 멀쩡한 연동을 끊어 놓으면 안 된다.
 *
 * <p>연동은 지우지 않는다. 사라진 연동은 사용자에게 아무것도 설명해 주지 못한다.
 */
@RequiredArgsConstructor
public class RefreshIntegrationConnection {

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthGateway oauth;
    private final Duration refreshLeeway;
    private final Clock clock;

    public IntegrationConnection refresh(UUID userId, UUID connectionId) {
        IntegrationConnection connection = connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        return ensureFreshAccessToken(connection);
    }

    /** 이미 신선하면 그대로 돌려준다. 다음 슬라이스(메시지 수집)가 요청 직전에 부를 자리다. */
    public IntegrationConnection ensureFreshAccessToken(IntegrationConnection connection) {
        Instant now = clock.instant();

        if (connection.statusAt(now) == IntegrationConnectionStatus.NEEDS_RECONSENT) {
            markNeedingReconsent(connection);
            throw new IntegrationNeedsReconsentException(connection.id());
        }
        if (!connection.needsRefreshAt(now, refreshLeeway)) {
            return connection;
        }

        try {
            IntegrationTokens tokens = oauth.refresh(connection.providerKey(), connection.refreshToken());
            return connections.save(connection.refreshedWith(tokens, now));
        } catch (IntegrationRefreshRejectedException rejected) {
            markNeedingReconsent(connection);
            throw new IntegrationNeedsReconsentException(connection.id());
        }
    }

    private void markNeedingReconsent(IntegrationConnection connection) {
        if (connection.status() != IntegrationConnectionStatus.NEEDS_RECONSENT) {
            // TODO(푸시): 여기가 사용자에게 "다시 연결해 주세요"를 알려야 하는 유일한 지점이다. 지금은
            // 앱 목록에 빨간 글씨로만 뜨므로, 앱을 열지 않는 사용자는 연동이 멈춘 줄 모른다. 푸시
            // 인프라가 생기면 이 자리에서 알림을 보낸다.
            connections.save(connection.needingReconsent());
        }
    }
}
