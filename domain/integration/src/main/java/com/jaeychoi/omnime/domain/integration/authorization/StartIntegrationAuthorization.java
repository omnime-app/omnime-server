package com.jaeychoi.omnime.domain.integration.authorization;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 모임에 붙일 연동의 인가 흐름을 연다. {@code state}는 서버가 만들어 사용자·모임에 묶어 저장하고, 앱에는 조립된 authorize URL과
 * {@code state}만 준다.
 *
 * <p><b>모임장만, 진행 중인 모임에만</b> 붙인다(10/05 정함 Q1). 여기서 먼저 보는 것은 제공자 화면에 들어가기 전에 멈추게 하려는
 * 것이고, 보증은 완료 자리의 잠금 안에 있다 — 로그인하는 사이 모임장을 넘겼거나 모임이 끝났을 수 있다.
 *
 * <p><b>연동 수 상한도 여기서 본다.</b> 완료 자리에서만 보면 사용자는 제공자 화면에서 로그인하고 승인까지 다 한 뒤에야 "더 붙일 수
 * 없다"를 듣는다. 판정의 보증은 여전히 완료 자리에 있다 — 그 사이에 개수가 바뀔 수 있고, 여기서 통과시킨 재연결이 실제로는 다른
 * 계정을 고를 수도 있다.
 */
@RequiredArgsConstructor
public class StartIntegrationAuthorization {

    private final IntegrationProviderRepository providers;
    private final AuthorizationRequestStore authorizationRequests;
    private final AuthorizationStateGenerator states;
    private final IntegrationOAuthGateway oauth;
    private final IntegrationConnectionRepository connections;
    private final IntegrationQuota quota;
    private final IntegrationTeams teams;
    private final Duration stateTtl;
    private final Clock clock;

    public StartedAuthorization start(UUID userId, UUID teamId, String providerKey) {
        IntegrationProvider provider = providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey));
        if (provider.kind() != IntegrationProviderKind.MESSENGER) {
            // 모임에 붙는 것은 메신저뿐이다. 캘린더는 내 캘린더를 맞추는 것이라 개인으로 둔다.
            throw new IntegrationProviderKindMismatchException(provider.key(), IntegrationProviderKind.MESSENGER);
        }
        if (!provider.available()) {
            throw new IntegrationProviderNotAvailableException(provider.key());
        }
        teams.requireActiveOwner(userId, teamId);

        if (!hasConnectionAwaitingReconsent(teamId, provider.key())) {
            quota.requireRoomForAnother(userId);
        }

        String state = states.generate();
        authorizationRequests.save(new AuthorizationRequest(
                state, userId, teamId, provider.key(), clock.instant().plus(stateTtl)));

        return new StartedAuthorization(oauth.authorizeUrl(provider.key(), state), state);
    }

    /**
     * 재동의가 필요한 연동을 다시 붙이는 것은 개수를 늘리지 않는다 — 완료 자리가 같은 행을 갈아 끼운다. 이것까지 막으면 상한만큼
     * 붙인 모임장은 토큰이 죽은 연동을 되살릴 길이 없고, 지우고 다시 붙이면 고른 대화방까지 잃는다. 이 모임에 이 제공자의 그런
     * 연동이 있으면 여기서는 통과시키고 판정을 완료 자리에 맡긴다.
     */
    private boolean hasConnectionAwaitingReconsent(UUID teamId, String providerKey) {
        return connections.findLiveByTeamId(teamId).stream()
                .anyMatch(connection -> connection.providerKey().equals(providerKey)
                        && connection.statusAt(clock.instant()) == IntegrationConnectionStatus.NEEDS_RECONSENT);
    }
}
