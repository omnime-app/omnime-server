package com.jaeychoi.omnime.domain.integration;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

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
 */
@RequiredArgsConstructor
public class ReplaceIntegrationRooms {

    private final ListIntegrationRooms rooms;
    private final IntegrationRoomRepository repository;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;
    private final MessageSubscriptionRepository subscriptions;
    private final MessageSubscriptionGateway subscriptionGateway;

    /**
     * 제공자가 주지 않은 방 id는 무시한다. 사용자가 나간 방이거나 이 계정의 방이 아니고, 이름을 알 수
     * 없어 저장할 수도 없다. 무엇이 실제로 저장됐는지는 반환값이 말해 준다.
     */
    public List<IntegrationRoomSelection> replace(UUID userId, UUID connectionId, Collection<String> externalRoomIds) {
        List<IntegrationRoomSelection> available = rooms.list(userId, connectionId);
        Set<String> requested = Set.copyOf(externalRoomIds);

        List<IntegrationRoom> selected = available.stream()
                .filter(room -> requested.contains(room.externalId()))
                .map(room -> new IntegrationRoom(room.externalId(), room.name()))
                .toList();
        repository.replaceAll(connectionId, selected);
        reconcileSubscriptions(userId, connectionId, selected);

        Set<String> stored = selected.stream().map(IntegrationRoom::externalId).collect(Collectors.toSet());
        return available.stream()
                .map(room -> new IntegrationRoomSelection(
                        room.externalId(), room.name(), stored.contains(room.externalId())))
                .toList();
    }

    /**
     * 빠진 방은 풀고 새로 들어온 방만 건다. 이미 걸려 있는 방을 다시 걸면 제공자 쪽에 같은 방의 등록이
     * 둘 생기고, 메시지 하나가 두 번 배달된다 — 저장은 유니크 제약이 막지만 본문 조회는 두 번 난다.
     */
    private void reconcileSubscriptions(UUID userId, UUID connectionId, List<IntegrationRoom> selected) {
        IntegrationConnection connection = connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        // 구독 등록은 제공자 API를 부른다. 만료 직전 토큰으로 보내면 도착할 때쯤 죽어 있다.
        IntegrationConnection fresh = refresh.ensureFreshAccessToken(connection);

        Set<String> selectedRoomIds =
                selected.stream().map(IntegrationRoom::externalId).collect(Collectors.toSet());
        List<MessageSubscription> existing = subscriptions.findAllByConnectionId(connectionId);

        List<MessageSubscription> stale = existing.stream()
                .filter(subscription -> !selectedRoomIds.contains(subscription.externalRoomId()))
                .toList();
        Set<String> alreadySubscribed = existing.stream()
                .map(MessageSubscription::externalRoomId)
                .filter(selectedRoomIds::contains)
                .collect(Collectors.toSet());
        List<IntegrationRoom> added = selected.stream()
                .filter(room -> !alreadySubscribed.contains(room.externalId()))
                .toList();

        unsubscribe(fresh, stale);
        subscribe(fresh, added);
    }

    /**
     * 제공자 쪽 해제가 실패해도 우리 행은 지운다. 사용자가 방을 뺐는데 "구독 중"인 행을 남겨 두면 다음
     * 저장이 그 방을 이미 구독한 것으로 보고 다시 걸지 않는다 — 연동 해제가 폐기 실패와 무관하게 삭제를
     * 진행하는 것과 같은 판단이다. 제공자 쪽에 남은 등록이 보내 오는 이벤트는 우리가 모르는 비밀값으로
     * 서명돼 있어 검증에서 걸러지고, 설령 통과해도 고르지 않은 방이라 수신 유스케이스가 버린다.
     */
    private void unsubscribe(IntegrationConnection connection, List<MessageSubscription> stale) {
        if (stale.isEmpty()) {
            return;
        }
        try {
            subscriptionGateway.unsubscribe(connection, stale);
        } catch (MessageSubscriptionFailedException failed) {
            // 제공자에게 닿지 못했다. 우리 쪽 상태는 사용자가 고른 그대로 맞춘다.
        }
        subscriptions.deleteAll(stale);
    }

    /** 걸지 못한 구독은 행이 없다는 사실로 남는다. 다음 저장이 그대로 다시 시도한다. */
    private void subscribe(IntegrationConnection connection, List<IntegrationRoom> added) {
        if (added.isEmpty()) {
            return;
        }
        try {
            subscriptions.saveAll(subscriptionGateway.subscribe(connection, added));
        } catch (MessageSubscriptionFailedException failed) {
            // 제공자에게 닿지 못했다. 선택은 이미 저장돼 있고 구독만 비어 있다.
        }
    }
}
