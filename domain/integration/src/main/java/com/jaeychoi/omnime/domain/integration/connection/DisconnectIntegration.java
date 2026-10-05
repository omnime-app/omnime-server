package com.jaeychoi.omnime.domain.integration.connection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.extern.slf4j.Slf4j;

/**
 * 연동을 끊는다. 제공자 쪽 구독을 풀고 토큰을 폐기한 뒤 우리 쪽 행을 지운다(방·구독·받은 메시지·주기 읽기·메신저 해석 잡이 함께
 * 지워진다). 길이 둘이다.
 *
 * <ul>
 *   <li><b>모임장이 끊는다</b>({@link #disconnect}) — 그 자리에서 끝낸다
 *   <li><b>모임 수명이 끊는다</b>({@link #completeRequested}) — 모임장 넘기기·종료·완전 삭제가 모임 잠금 안에서 해제 요청만 적고,
 *       작업이 커밋 뒤에 이것으로 마친다. 잠금 안에서 제공자를 부르지 않는다
 * </ul>
 *
 * <p>구독 해제와 폐기가 실패해도 삭제는 진행된다. 끊겠다고 했는데 제공자가 응답하지 않는다는 이유로 토큰을 계속 들고 있는 것이 더
 * 나쁘다. 제공자 쪽에 남은 등록이 보내 오는 이벤트는 고른 방이 없어 수신 유스케이스가 버린다.
 */
@Slf4j
public class DisconnectIntegration {

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthGateway oauth;
    private final IntegrationTeams teams;
    private final RefreshIntegrationConnection refresh;
    private final MessageSubscriptionRepository subscriptions;
    private final Map<String, MessageSubscriptionGateway> subscriptionGateways;

    public DisconnectIntegration(
            IntegrationConnectionRepository connections,
            IntegrationOAuthGateway oauth,
            IntegrationTeams teams,
            RefreshIntegrationConnection refresh,
            MessageSubscriptionRepository subscriptions,
            List<MessageSubscriptionGateway> subscriptionGateways) {
        Map<String, MessageSubscriptionGateway> byProviderKey = new LinkedHashMap<>();
        subscriptionGateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.connections = connections;
        this.oauth = oauth;
        this.teams = teams;
        this.refresh = refresh;
        this.subscriptions = subscriptions;
        this.subscriptionGateways = Map.copyOf(byProviderKey);
    }

    /** 모임장만 끊는다. 경로의 모임과 연동의 모임이 다르면 404다. */
    public void disconnect(UUID userId, UUID teamId, UUID connectionId) {
        teams.requireOwner(userId, teamId);
        IntegrationConnection connection = connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        tearDown(connection);
    }

    /**
     * 해제를 기다리는 줄을 {@code limit}개까지 마친다. 한 줄의 실패가 나머지를 막지 않는다 — 그 줄은 남아 다음 회차에 다시 집힌다.
     * 해제 요청이 적힌 순간 이미 읽지 않고 한도·목록에서 빠지므로, 늦어져도 사용자에게 보이는 것은 같다.
     *
     * @return 마친 줄 수
     */
    public int completeRequested(int limit) {
        int done = 0;
        for (IntegrationConnection connection : connections.findDisconnectRequested(limit)) {
            if (completeRequested(connection.id())) {
                done++;
            }
        }
        return done;
    }

    /** 해제를 기다리는 줄 하나를 마친다. 이미 지워졌거나 해제 요청이 없는 줄이면 아무것도 하지 않는다. */
    public boolean completeRequested(UUID connectionId) {
        try {
            return connections
                    .findById(connectionId)
                    .filter(IntegrationConnection::disconnectRequested)
                    .map(connection -> {
                        tearDown(connection);
                        return true;
                    })
                    .orElse(false);
        } catch (RuntimeException failure) {
            log.warn("requested disconnect of connection {} failed: {}", connectionId, failure.toString());
            return false;
        }
    }

    private void tearDown(IntegrationConnection connection) {
        unsubscribe(connection);
        oauth.revoke(connection.providerKey(), connection.accessToken());
        connections.deleteById(connection.id());
    }

    /**
     * 웹훅 구독을 제공자 쪽에서 푼다. 등록이 없거나 이 제공자에게 걸 것이 없으면 건너뛴다. 토큰을 되살리지 못하거나 제공자가 응답하지
     * 않으면 넘어간다 — 우리 행은 어차피 지운다.
     */
    private void unsubscribe(IntegrationConnection connection) {
        MessageSubscriptionGateway gateway = subscriptionGateways.get(connection.providerKey());
        if (gateway == null) {
            return;
        }
        List<MessageSubscription> existing = subscriptions.findAllByConnectionId(connection.id());
        if (existing.isEmpty()) {
            return;
        }
        try {
            gateway.unsubscribe(refresh.ensureFreshAccessToken(connection), existing);
        } catch (IntegrationNeedsReconsentException | MessageSubscriptionFailedException unreachable) {
            log.info("provider subscription of connection {} left behind: {}", connection.id(), unreachable.toString());
        }
    }
}
