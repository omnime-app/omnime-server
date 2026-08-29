package com.jaeychoi.omnime.domain.integration;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 콜백을 받아 연동을 만든다.
 *
 * <p>콜백은 제공자가 브라우저를 우리 서버로 되돌리며 도착한다. 그 요청에는 로그인 토큰이 없으므로
 * 이 연동이 누구 것인지 알려주는 유일한 단서가 {@code state}다. 그래서 {@code state}는 시작할 때
 * 사용자·제공자와 함께 저장해 두고, 여기서 그것을 꺼내 주인을 되찾는다.
 *
 * <p>{@code state}는 한 번만 쓰인다. 꺼내는 순간 지워지므로 같은 콜백을 두 번 보내도 두 번째는
 * 통과하지 못한다. 예측 불가능한 값이므로 남이 만든 {@code state}로 남의 계정에 연동을 붙일 수 없다.
 */
@RequiredArgsConstructor
public class CompleteIntegrationAuthorization {

    private final IntegrationProviderRepository providers;
    private final AuthorizationRequestStore authorizationRequests;
    private final IntegrationOAuthGateway oauth;
    private final IntegrationAccountLookup accounts;
    private final IntegrationConnectionRepository connections;
    private final Clock clock;

    public IntegrationConnection complete(String providerKey, String code, String state) {
        IntegrationProvider provider = providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey));

        AuthorizationRequest request =
                authorizationRequests.consume(state).orElseThrow(InvalidAuthorizationStateException::new);
        Instant now = clock.instant();
        if (!request.providerKey().equals(provider.key()) || request.isExpiredAt(now)) {
            throw new InvalidAuthorizationStateException();
        }
        UUID userId = request.userId();

        IntegrationTokens tokens = oauth.exchangeCode(provider.key(), code);
        IntegrationIdentity identity = accounts.lookup(provider.key(), tokens.accessToken());

        // 같은 계정을 다시 연동했으면 그 행을 갈아 끼우고, 다른 계정이면 새 연동이 된다. 계정을 보지 않고
        // 제공자만 보면 Slack에서 두 번째 워크스페이스가 첫 번째를 덮어쓴다 — 토큰이 워크스페이스마다
        // 따로여서, 덮어쓰는 순간 앞의 워크스페이스는 읽을 방법이 사라진다.
        return connections.save(connections
                .findByUserIdAndProviderKeyAndExternalAccountId(userId, provider.key(), identity.subject())
                .map(existing -> existing.reconnectedWith(identity, tokens, now))
                .orElseGet(() -> IntegrationConnection.connect(userId, provider.key(), identity, tokens, now)));
    }
}
