package com.jaeychoi.omnime.domain.integration.message;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

/**
 * 연동한 메신저에서 온 이벤트 하나를 받아 저장한다.
 *
 * <p>제공자별 차이는 {@link InboundEventGateway} 뒤에 있고, 여기서는 두 제공자가 <b>같은 보증</b>을
 * 갖도록 공통 단계를 세운다.
 *
 * <ol>
 *   <li>서명 검증 — 이 경로에는 로그인 토큰이 없으므로 신원은 여기서만 선다
 *   <li>연동 식별 — 이벤트가 가리키는 외부 계정으로 연결을 찾는다
 *   <li><b>고른 방인지 확인</b> — 아니면 조용히 버린다
 *   <li>중복 제거
 *   <li>본문 확보 후 저장 — 본문을 얻지 못한 메시지는 그 하나만 버린다({@link
 *       InboundMessageUnavailableException})
 * </ol>
 *
 * <p>3번이 이 유스케이스의 핵심이다. 설치 단위로 구독하는 제공자는 사용자가 고르지 않은 대화의
 * 메시지까지 보내 온다. 그 필터를 제공자 어댑터에 맡기면 제공자를 하나 더 붙일 때마다 같은 규칙을
 * 다시 구현해야 하고, 한 곳에서만 빠져도 사용자가 고르지 않은 대화가 저장된다.
 *
 * <p><b>이벤트를 동기로 끝까지 처리한다.</b> 응답을 늦게 주면 제공자가 재전송하지만, 재전송은
 * {@code (connection_id, external_message_id)} 유니크 제약이 막으므로 중복이 아니라 낭비로 끝난다.
 * 반대로 먼저 200을 주고 뒤에서 처리하면, 그 뒤가 실패했을 때 제공자는 이미 성공으로 알고 있어 다시
 * 보내지 않는다 — 큐도 재시도도 없는 지금 그것은 조용한 유실이다. 실제로 무거운 것은 본문을 따로
 * 불러야 하는 제공자뿐이고, 3초 제한을 두는 제공자는 본문이 이벤트에 실려 와 부를 곳이 없다.
 */
public class ReceiveIntegrationMessage {

    private final Map<String, InboundEventGateway> gateways;
    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final ReceivedMessageRepository receivedMessages;
    private final RefreshIntegrationConnection refresh;
    private final Clock clock;

    public ReceiveIntegrationMessage(
            List<InboundEventGateway> gateways,
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            ReceivedMessageRepository receivedMessages,
            RefreshIntegrationConnection refresh,
            Clock clock) {
        Map<String, InboundEventGateway> byProviderKey = new LinkedHashMap<>();
        gateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.gateways = Map.copyOf(byProviderKey);
        this.connections = connections;
        this.rooms = rooms;
        this.receivedMessages = receivedMessages;
        this.refresh = refresh;
        this.clock = clock;
    }

    public InboundEventOutcome receive(RawInboundEvent event) {
        InboundEventGateway gateway = gatewayFor(event.providerKey());

        // 핸드셰이크보다 먼저 검증한다. 확인 요청에도 서명이 실려 오고, 검증을 뒤로 미루면 누구나
        // 우리에게 아무 문자열이나 되돌려 주게 만들 수 있다.
        gateway.verify(event);

        return gateway.handshake(event).map(InboundEventOutcome::handshake).orElseGet(() -> store(gateway, event));
    }

    private InboundEventOutcome store(InboundEventGateway gateway, RawInboundEvent event) {
        int stored = 0;
        int ignored = 0;
        for (InboundMessageRef ref : gateway.parse(event)) {
            List<IntegrationConnection> targets =
                    connections.findAllByProviderKeyAndExternalAccountId(event.providerKey(), ref.externalAccountId());
            if (targets.isEmpty()) {
                ignored++;
            }
            for (IntegrationConnection connection : targets) {
                if (storeFor(gateway, connection, ref)) {
                    stored++;
                } else {
                    ignored++;
                }
            }
        }
        return InboundEventOutcome.received(stored, ignored);
    }

    private boolean storeFor(InboundEventGateway gateway, IntegrationConnection connection, InboundMessageRef ref) {
        if (!isChosen(connection.id(), ref.externalRoomId())) {
            return false;
        }
        if (receivedMessages.existsByConnectionIdAndExternalMessageId(connection.id(), ref.externalMessageId())) {
            return false;
        }

        IntegrationConnection fresh;
        try {
            // 본문을 부르는 제공자는 토큰이 필요하다. 갱신은 갱신을 아는 쪽에 맡긴다.
            fresh = refresh.ensureFreshAccessToken(connection);
        } catch (IntegrationNeedsReconsentException needsReconsent) {
            // 사용자가 다시 연결하기 전에는 본문을 가져올 방법이 없다. 연동은 이미 재동의 상태로
            // 내려가 앱이 안내하고 있으므로, 여기서 요청을 실패시켜 제공자에게 재전송을 시키지 않는다.
            return false;
        }

        InboundMessage message;
        try {
            message = gateway.materialize(fresh, ref);
        } catch (InboundMessageUnavailableException unavailable) {
            // 본문을 부르는 제공자에게서만 온다. 이 메시지 하나를 포기하고 이벤트는 정상으로 끝낸다 —
            // 요청을 실패시키면 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면 웹훅을 아예 꺼 버린다.
            return false;
        }
        return receivedMessages
                .saveIfAbsent(ReceivedMessage.receive(fresh.id(), message, clock.instant()))
                .isPresent();
    }

    /**
     * 사용자가 고르지 않은 방의 메시지는 저장하지 않는다. 설치 단위로 구독하는 제공자는 고르지 않은
     * 대화의 메시지도 보내 오므로, 이 검사가 없으면 사용자가 동의한 적 없는 대화가 우리 저장소에 남는다.
     */
    private boolean isChosen(UUID connectionId, String externalRoomId) {
        Set<String> chosen = rooms.findAllByConnectionId(connectionId).stream()
                .map(IntegrationRoom::externalId)
                .collect(Collectors.toSet());
        return chosen.contains(externalRoomId);
    }

    private InboundEventGateway gatewayFor(String providerKey) {
        InboundEventGateway gateway = gateways.get(providerKey);
        if (gateway == null) {
            throw new IntegrationProviderNotFoundException(providerKey);
        }
        return gateway;
    }
}
