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
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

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
 *
 * <p><b>붙일 모임도 {@code state}가 든다.</b> 저장은 사용자 → 모임 잠금 안에서 한다({@link IntegrationTeams#asActiveOwner}) —
 * 로그인하는 사이 모임장을 넘겼거나 모임이 끝났으면 거기서 막히고(모임 쪽 예외), 같은 사람이 콜백 둘을 동시에 보내도 한도를 세고
 * 넣는 일이 줄을 선다. 제공자 호출(토큰 교환·내 정보)은 잠금 밖에서 먼저 끝낸다.
 */
@RequiredArgsConstructor
public class CompleteIntegrationAuthorization {

    private final IntegrationProviderRepository providers;
    private final AuthorizationRequestStore authorizationRequests;
    private final IntegrationOAuthGateway oauth;
    private final IntegrationAccountLookup accounts;
    private final IntegrationConnectionRepository connections;

    private final IntegrationQuota quota;

    private final IntegrationTeams teams;

    private final Clock clock;

    /**
     * <b>기다린다고 풀리지 않는 상한이다.</b> 지금 붙어 있는 개수가 조건이므로, 사용자가 할 일은
     * 하나를 빼거나 구독하는 것뿐이다 — 그래서 응답도 "잠시 후 다시"가 아니다.
     *
     * <p>인가를 시작하는 자리({@link StartIntegrationAuthorization})도 같은 검사를 해서 사용자가 제공자
     * 화면에 들어가기 전에 멈추게 한다. 그래도 <b>보증은 여기다</b> — 그 사이에 개수가 바뀔 수 있고,
     * 재연결로 통과한 인가가 실제로는 다른 계정을 고를 수 있다. 판정은 실제로 늘어나는 이 자리에 둔다.
     */
    private void requireRoomForAnotherConnection(UUID userId) {
        quota.requireRoomForAnother(userId);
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
        UUID teamId = request.teamId();

        IntegrationTokens tokens = oauth.exchangeCode(provider.key(), code);
        // 신원은 제공자의 "내 정보" API에서, 이 인가가 걸린 공간은 토큰 응답에서 온다. 출처가 다르므로
        // 여기서 합친다. 설치 대상을 주지 않는 제공자에게는 계정 신원이 그대로 남는다.
        IntegrationIdentity identity =
                accounts.lookup(provider.key(), tokens.accessToken()).installedInto(tokens.installation());

        // 같은 것을 이 모임에 다시 연동했으면 그 행을 갈아 끼우고, 다른 것이면 새 연동이 된다. 제공자만 보면 Slack에서 두 번째
        // 워크스페이스가, Discord에서 두 번째 서버가 첫 번째를 덮어쓴다 — 토큰과 봇이 그 공간 하나에만 걸려 있어서, 덮어쓰는 순간
        // 앞의 공간은 읽을 방법이 사라진다.
        return teams.asActiveOwner(
                userId,
                teamId,
                () -> connections.save(connections
                        .findLiveByTeamIdAndProviderKeyAndExternalAccountId(teamId, provider.key(), identity.subject())
                        .map(existing -> existing.reconnectedWith(identity, tokens, now))
                        .orElseGet(() -> {
                            // **다시 연결하는 것은 세지 않는다.** 위 분기를 탄 경우는 이미 있던 행을 갈아 끼우는 것이라 개수가 늘지
                            // 않는다. 여기서만 새로 하나가 생긴다.
                            requireRoomForAnotherConnection(userId);
                            return IntegrationConnection.connect(userId, teamId, provider.key(), identity, tokens, now);
                        })));
    }
}
