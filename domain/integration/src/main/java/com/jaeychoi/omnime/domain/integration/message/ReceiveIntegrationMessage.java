package com.jaeychoi.omnime.domain.integration.message;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import lombok.extern.slf4j.Slf4j;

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
 *   <li>본문 확보 — 본문을 얻지 못한 메시지는 그 하나만 버린다({@link InboundMessageUnavailableException})
 *   <li><b>관문</b> — 완전히 무관한 잡담은 저장하지 않는다
 *   <li>저장 후 선별 대기열에 싣기
 * </ol>
 *
 * <p>3번이 이 유스케이스의 핵심이다. 설치 단위로 구독하는 제공자는 사용자가 고르지 않은 대화의
 * 메시지까지 보내 온다. 그 필터를 제공자 어댑터에 맡기면 제공자를 하나 더 붙일 때마다 같은 규칙을
 * 다시 구현해야 하고, 한 곳에서만 빠져도 사용자가 고르지 않은 대화가 저장된다.
 *
 * <p><b>응답 안에서 하는 일은 관문을 지나 저장하고 선별 대기열에 싣는 것까지다.</b> AI는 여기서 부르지
 * 않는다 — Slack처럼 3초 안에 답해야 하는 제공자를 AI 응답 시간에 매달아 둘 이유가 없다. 해석이
 * {@code interpretation_jobs}에 남고 그 {@code status}가 진실이므로 워커가 죽어도 스윕이 되찾는다.
 *
 * <p><b>관문이 저장 앞에 서는 이유는 저장하지 않기 위해서다.</b> 남긴 뒤 지우면 그 순간 이미 디스크에
 * 쓴 것이다. 다만 관문이 보는 것은 "완전히 무관한가"까지이고, "정말 일정 얘기인가"는 선별 워커가
 * 판정한다 — 남길지를 해석 기준으로 정하면 애매한 메시지가 저장도 되기 전에 사라진다.
 *
 * <p>임베딩은 여기서 뜬다. 판정은 워커가 하지만 벡터는 메시지의 성질이라 메시지와 함께 저장돼야,
 * 워커가 일을 받았을 때 필요한 것이 이미 DB에 있고 큐가 사라져도 복구된다.
 *
 * <p>재전송은 여전히 {@code (connection_id, external_message_id)} 유니크가 막고, 같은 메시지로 잡이
 * 두 번 생기는 것은 {@code interpretation_jobs.source_message_id} 유니크가 막는다. 걸러 낸 메시지의
 * 행을 지우지 않는 것도 이 때문이다 — 지우면 재전송이 같은 잡담을 다시 임베딩한다.
 */
@Slf4j
public class ReceiveIntegrationMessage {

    private final Map<String, InboundEventGateway> gateways;
    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final ReceivedMessageRepository receivedMessages;
    private final RefreshIntegrationConnection refresh;
    private final MessageRelevanceGateway relevance;
    private final MessageScreeningGateway screening;
    private final Clock clock;

    public ReceiveIntegrationMessage(
            List<InboundEventGateway> gateways,
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            ReceivedMessageRepository receivedMessages,
            RefreshIntegrationConnection refresh,
            MessageRelevanceGateway relevance,
            MessageScreeningGateway screening,
            Clock clock) {
        Map<String, InboundEventGateway> byProviderKey = new LinkedHashMap<>();
        gateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.gateways = Map.copyOf(byProviderKey);
        this.connections = connections;
        this.rooms = rooms;
        this.receivedMessages = receivedMessages;
        this.refresh = refresh;
        this.relevance = relevance;
        this.screening = screening;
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
        int discarded = 0;
        int ignored = 0;
        for (InboundMessageRef ref : gateway.parse(event)) {
            List<IntegrationConnection> targets =
                    connections.findAllByProviderKeyAndExternalAccountId(event.providerKey(), ref.externalAccountId());
            if (targets.isEmpty()) {
                ignored++;
            }
            for (IntegrationConnection connection : targets) {
                switch (storeFor(gateway, connection, ref)) {
                    case STORED -> stored++;
                    case DISCARDED -> discarded++;
                    case IGNORED -> ignored++;
                }
            }
        }
        return InboundEventOutcome.received(stored, discarded, ignored);
    }

    private StoreResult storeFor(InboundEventGateway gateway, IntegrationConnection connection, InboundMessageRef ref) {
        if (!isChosen(connection.id(), ref.externalRoomId())) {
            return StoreResult.IGNORED;
        }
        if (receivedMessages.existsByConnectionIdAndExternalMessageId(connection.id(), ref.externalMessageId())) {
            return StoreResult.IGNORED;
        }

        IntegrationConnection fresh;
        try {
            // 본문을 부르는 제공자는 토큰이 필요하다. 갱신은 갱신을 아는 쪽에 맡긴다.
            fresh = refresh.ensureFreshAccessToken(connection);
        } catch (IntegrationNeedsReconsentException needsReconsent) {
            // 사용자가 다시 연결하기 전에는 본문을 가져올 방법이 없다. 연동은 이미 재동의 상태로
            // 내려가 앱이 안내하고 있으므로, 여기서 요청을 실패시켜 제공자에게 재전송을 시키지 않는다.
            return StoreResult.IGNORED;
        }

        InboundMessage message;
        try {
            message = gateway.materialize(fresh, ref);
        } catch (InboundMessageUnavailableException unavailable) {
            // 본문을 부르는 제공자에게서만 온다. 이 메시지 하나를 포기하고 이벤트는 정상으로 끝낸다 —
            // 요청을 실패시키면 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면 웹훅을 아예 꺼 버린다.
            return StoreResult.IGNORED;
        }

        // 관문이 저장 <b>앞</b>에 선다. 남기지 않기로 한 것을 일단 남긴 뒤 지우면 그 순간 이미
        // 디스크에 쓴 것이고, 그때부터는 "저장하지 않는다"가 정확한 말이 아니게 된다.
        InboundMessageScreening screened = relevance.screen(message.text());
        if (!screened.worthKeeping()) {
            return StoreResult.DISCARDED;
        }

        Optional<ReceivedMessage> stored =
                receivedMessages.saveIfAbsent(ReceivedMessage.receive(fresh.id(), message, screened, clock.instant()));
        stored.ifPresent(this::handOffForScreening);
        return stored.isPresent() ? StoreResult.STORED : StoreResult.IGNORED;
    }

    /** 한 메시지를 두고 이 경로가 낼 수 있는 결말. 세는 자리가 셋을 구분해야 로그가 답을 준다. */
    private enum StoreResult {
        STORED,
        DISCARDED,
        IGNORED
    }

    /**
     * 싣지 못해도 메시지는 이미 저장돼 있고 {@code PENDING}으로 남는다. 복구 스윕이 되찾으므로 여기서
     * 요청을 실패시키지 않는다 — 실패시키면 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면 웹훅을
     * 아예 꺼 버린다. 사용자가 고른 모든 방이 함께 조용해지는 것보다 한 건이 늦는 편이 낫다.
     */
    private void handOffForScreening(ReceivedMessage message) {
        try {
            screening.submit(message.id());
        } catch (RuntimeException notQueued) {
            log.warn("message was stored but not queued for screening: {}", notQueued.toString());
        }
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
