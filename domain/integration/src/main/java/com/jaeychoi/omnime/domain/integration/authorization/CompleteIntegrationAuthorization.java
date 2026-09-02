package com.jaeychoi.omnime.domain.integration.authorization;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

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

    /** 한 사람이 붙일 수 있는 연동 수. 값이 설정인 이유는 이것이 곧 요금제가 되기 때문이다. */
    private final int maxConnections;

    private final Clock clock;

    /**
     * <b>기다린다고 풀리지 않는 상한이다.</b> 지금 붙어 있는 개수가 조건이므로, 사용자가 할 일은
     * 하나를 빼거나 구독하는 것뿐이다 — 그래서 응답도 "잠시 후 다시"가 아니다.
     *
     * <p>인가를 마친 <b>뒤에</b> 본다. 앞에서 막으면 사용자가 제공자 화면에서 승인까지 다 한 다음에
     * 거절당하는 대신 아예 시작하지 못하지만, 그러려면 인가를 시작하는 자리에서도 같은 검사를 해야
     * 하고 그 사이에 개수가 바뀔 수 있다. 판정은 실제로 늘어나는 이 자리 하나에 둔다.
     */
    private void requireRoomForAnotherConnection(UUID userId) {
        int connected = connections.findAllByUserId(userId).size();
        if (connected >= maxConnections) {
            throw new PlanLimitExceededException(PlanLimit.INTEGRATION_LIMIT, "연동은 " + maxConnections + "개까지 붙일 수 있어요");
        }
    }

    public IntegrationConnection complete(String providerKey, String code, String state) {
        IntegrationProvider provider = providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey));

        AuthorizationRequest request =
                // **여기만 Redis가 먼저다.** 다른 유스케이스는 DB를 먼저 하고 Redis를 커밋 뒤로
                // 미루지만, 이 state는 데이터가 아니라 1회용 열쇠다. 연동을 저장한 뒤에 걷으면 같은
                // 콜백을 다시 보내 연동을 한 번 더 만들 수 있다 — 먼저 걷는 것이 그 재생을 막는다.
                // 걷은 뒤 저장이 실패하면 사용자는 인가를 다시 받는다. 번거로울 뿐 새는 것은 없다.
                authorizationRequests.consume(state).orElseThrow(InvalidAuthorizationStateException::new);
        Instant now = clock.instant();
        if (!request.providerKey().equals(provider.key()) || request.isExpiredAt(now)) {
            throw new InvalidAuthorizationStateException();
        }
        UUID userId = request.userId();

        IntegrationTokens tokens = oauth.exchangeCode(provider.key(), code);
        // 신원은 제공자의 "내 정보" API에서, 이 인가가 걸린 공간은 토큰 응답에서 온다. 출처가 다르므로
        // 여기서 합친다. 설치 대상을 주지 않는 제공자에게는 계정 신원이 그대로 남는다.
        IntegrationIdentity identity =
                accounts.lookup(provider.key(), tokens.accessToken()).installedInto(tokens.installation());

        // 같은 것을 다시 연동했으면 그 행을 갈아 끼우고, 다른 것이면 새 연동이 된다. 제공자만 보면
        // Slack에서 두 번째 워크스페이스가, Discord에서 두 번째 서버가 첫 번째를 덮어쓴다 — 토큰과 봇이
        // 그 공간 하나에만 걸려 있어서, 덮어쓰는 순간 앞의 공간은 읽을 방법이 사라진다.
        return connections.save(connections
                .findByUserIdAndProviderKeyAndExternalAccountId(userId, provider.key(), identity.subject())
                .map(existing -> existing.reconnectedWith(identity, tokens, now))
                .orElseGet(() -> {
                    // **다시 연결하는 것은 세지 않는다.** 위 분기를 탄 경우는 이미 있던 행을 갈아
                    // 끼우는 것이라 개수가 늘지 않는다. 여기서만 새로 하나가 생긴다.
                    requireRoomForAnotherConnection(userId);
                    return IntegrationConnection.connect(userId, provider.key(), identity, tokens, now);
                }));
    }
}
