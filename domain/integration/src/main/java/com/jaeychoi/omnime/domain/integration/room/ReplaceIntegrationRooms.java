package com.jaeychoi.omnime.domain.integration.room;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.poll.PolledRoomRepository;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

/**
 * 사용자가 고른 방을 저장하고, 그 방들의 메시지가 우리에게 오도록 구독을 맞춘다. 받은 목록으로 통째로
 * 갈아 끼운다.
 *
 * <p>추가·삭제를 따로 받지 않는 이유는 클라이언트가 순서를 틀렸을 때 서버 상태가 사용자가 본 화면과
 * 어긋나기 때문이다. 빈 목록은 "아무것도 고르지 않았다"는 뜻이고 그대로 반영된다.
 *
 * <p>이름은 요청이 아니라 제공자에게서 가져온다. 클라이언트가 보낸 이름을 믿으면 아무 문자열이나
 * 저장되고, 애초에 그 방이 이 계정의 방인지도 확인할 수 없다.
 *
 * <p><b>구독 등록이 실패해도 선택은 저장된다.</b> 선택은 사용자가 우리에게 밝힌 의도이고 구독은 그것을
 * 제공자 쪽에 반영한 부수 효과다. 제공자가 흔들렸다는 이유로 의도를 되돌리는 것은 갱신 실패로 연동
 * 행을 지우지 않는다는 규칙과 같은 자리에 있다. 특히 선택을 <b>푸는</b> 요청까지 막히면 사용자가
 * 수집을 멈출 방법이 사라진다 — 실패의 두 방향 중 훨씬 나쁜 쪽이다. 걸지 못한 구독은 행이 없다는
 * 사실로 남고, 다음 저장에서 그대로 다시 시도된다.
 *
 * <p>구독 어댑터는 제공자마다 하나씩이고 없을 수도 있다. 설치 단위로 이미 모든 메시지를 보내 주는
 * 제공자에게는 걸 것이 없으므로 어댑터가 없는 것이 맞는 모습이고, 그때 이 유스케이스는 선택만 저장하고
 * 끝난다.
 *
 * <p>주기적으로 읽는 제공자(네이버 밴드)는 뺀 방의 읽기 상태(차례·지문·보내지 않은 글)를 함께 지운다. 뺀
 * 방의 글은 더 받지 않고, 다시 고르면 처음 보는 방이 되어 그 사이의 글을 가져오지 않는다. 다른 제공자에게는
 * 지울 것이 없다.
 *
 * <p>모임장만 고른다. 방 수 상한은 <b>연동한 사람(모임장)</b>의 요금제로 잰다(무료 2개). 이미 더 많이 고른 연동은 그대로 두고 다음
 * 저장 때 막는다.
 */
public class ReplaceIntegrationRooms {

    private final ListIntegrationRooms rooms;
    private final IntegrationRoomQuota quota;
    private final IntegrationRoomRepository repository;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;
    private final MessageSubscriptionRepository subscriptions;
    private final Map<String, MessageSubscriptionGateway> subscriptionGateways;
    private final PolledRoomRepository polledRooms;
    private final IntegrationTeams teams;

    public ReplaceIntegrationRooms(
            ListIntegrationRooms rooms,
            IntegrationRoomQuota quota,
            IntegrationRoomRepository repository,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refresh,
            MessageSubscriptionRepository subscriptions,
            List<MessageSubscriptionGateway> subscriptionGateways,
            PolledRoomRepository polledRooms,
            IntegrationTeams teams) {
        Map<String, MessageSubscriptionGateway> byProviderKey = new LinkedHashMap<>();
        subscriptionGateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.rooms = rooms;
        this.quota = quota;
        this.repository = repository;
        this.connections = connections;
        this.refresh = refresh;
        this.subscriptions = subscriptions;
        this.subscriptionGateways = Map.copyOf(byProviderKey);
        this.polledRooms = polledRooms;
        this.teams = teams;
    }

    /**
     * 제공자가 주지 않은 방 id는 무시한다. 사용자가 나간 방이거나 이 계정의 방이 아니고, 이름을 알 수
     * 없어 저장할 수도 없다. 무엇이 실제로 저장됐는지는 반환값이 말해 준다.
     *
     * <p>상한은 제공자에게 묻기 <b>전에</b> 본다. 넘은 요청은 어차피 저장되지 않으므로 외부 호출을
     * 일으킬 이유가 없다.
     */
    public List<IntegrationRoomSelection> replace(
            UUID userId, UUID teamId, UUID connectionId, Collection<String> externalRoomIds) {
        teams.requireOwner(userId, teamId);
        IntegrationConnection connection = connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        quota.requireWithin(connection.userId(), externalRoomIds);
        List<IntegrationRoomSelection> available = rooms.listFor(connection);
        Set<String> requested = Set.copyOf(externalRoomIds);

        List<IntegrationRoom> selected = available.stream()
                .filter(room -> requested.contains(room.externalId()))
                .map(room -> new IntegrationRoom(room.externalId(), room.name()))
                .toList();
        repository.replaceAll(connectionId, selected);
        Set<String> stored = selected.stream().map(IntegrationRoom::externalId).collect(Collectors.toSet());
        polledRooms.retainOnly(connectionId, stored);
        // 목록을 부르며 토큰이 갈렸을 수 있다. 낡은 토큰으로 제공자를 부르지 않게 다시 읽는다.
        reconcileSubscriptions(connections.findById(connectionId).orElse(connection), selected);

        return available.stream()
                .map(room -> new IntegrationRoomSelection(
                        room.externalId(), room.name(), stored.contains(room.externalId())))
                .toList();
    }

    /**
     * 등록은 방이 아니라 <b>연동</b>에 하나다. 그래서 맞출 것은 두 가지뿐이다 — 고른 방이 하나라도
     * 있으면 등록이 있어야 하고, 하나도 없으면 등록이 없어야 한다.
     *
     * <p>고른 방이 바뀌어도 등록은 그대로 둔다. 등록이 어느 방을 가리키지 않으므로 다시 걸 이유가 없고,
     * 다시 걸면 제공자 쪽에 등록이 둘 생겨 메시지 하나가 두 번 배달된다 — 저장은 유니크 제약이 막지만
     * 본문 조회는 두 번 난다.
     *
     * <p><b>방을 전부 빼면 등록을 지운다.</b> 이것이 사용자가 수집을 멈추는 유일한 경로다. 지우지 않고
     * 두면 고른 방이 없어 저장은 안 되지만 제공자는 계속 보내고 우리는 계속 본문을 부른다.
     */
    private void reconcileSubscriptions(IntegrationConnection connection, List<IntegrationRoom> selected) {
        UUID connectionId = connection.id();
        MessageSubscriptionGateway gateway = subscriptionGateways.get(connection.providerKey());
        if (gateway == null) {
            // 이 제공자는 우리가 걸 것이 없다. 선택은 이미 저장됐고 메시지는 설치 단위 구독으로 온다.
            return;
        }

        List<MessageSubscription> existing = subscriptions.findAllByConnectionId(connectionId);
        if (selected.isEmpty() == existing.isEmpty()) {
            // 이미 맞다. 제공자를 부르지 않으므로 토큰을 갱신할 이유도 없다.
            return;
        }

        // 등록은 제공자 API를 부른다. 만료 직전 토큰으로 보내면 도착할 때쯤 죽어 있다.
        IntegrationConnection fresh = refresh.ensureFreshAccessToken(connection);
        if (selected.isEmpty()) {
            unsubscribe(gateway, fresh, existing);
        } else {
            subscribe(gateway, fresh, selected);
        }
    }

    /**
     * 제공자 쪽 해제가 실패해도 우리 행은 지운다. 사용자가 방을 전부 뺐는데 "구독 중"인 행을 남겨 두면
     * 다음 저장이 이미 걸린 것으로 보고 다시 걸지 않는다 — 연동 해제가 폐기 실패와 무관하게 삭제를
     * 진행하는 것과 같은 판단이다. 제공자 쪽에 남은 등록이 보내 오는 이벤트는 우리가 모르는 비밀값으로
     * 서명돼 있어 검증에서 걸러지고, 설령 통과해도 고른 방이 하나도 없어 수신 유스케이스가 버린다.
     */
    private void unsubscribe(
            MessageSubscriptionGateway gateway, IntegrationConnection connection, List<MessageSubscription> stale) {
        try {
            gateway.unsubscribe(connection, stale);
        } catch (MessageSubscriptionFailedException failed) {
            // 제공자에게 닿지 못했다. 우리 쪽 상태는 사용자가 고른 그대로 맞춘다.
        }
        subscriptions.deleteAll(stale);
    }

    /** 걸지 못한 구독은 행이 없다는 사실로 남는다. 다음 저장이 그대로 다시 시도한다. */
    private void subscribe(
            MessageSubscriptionGateway gateway, IntegrationConnection connection, List<IntegrationRoom> selected) {
        try {
            subscriptions.saveAll(gateway.subscribe(connection, selected));
        } catch (MessageSubscriptionFailedException failed) {
            // 제공자에게 닿지 못했다. 선택은 이미 저장돼 있고 구독만 비어 있다.
        }
    }
}
