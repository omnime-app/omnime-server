package com.jaeychoi.omnime.domain.integration.message;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;

import lombok.extern.slf4j.Slf4j;

/**
 * 연동한 메신저에서 온 이벤트 하나를 받아 선별 대기열에 싣는다.
 *
 * <p>제공자별 차이는 {@link InboundEventGateway} 뒤에 있고, 여기서는 모든 제공자가 <b>같은 보증</b>을
 * 갖도록 공통 단계를 세운다.
 *
 * <ol>
 *   <li>서명 검증 — 이 경로에는 로그인 토큰이 없으므로 신원은 여기서만 선다
 *   <li><b>이미 본 메시지인지</b> — (제공자, 방, 메시지 id)를 하루 기억해 두 번째부터는 버린다
 *   <li><b>이 방을 고른 사람이 있는지</b> — 없으면 조용히 버린다
 *   <li>본문 확보 — <b>한 번</b>, 고른 사람 가운데 한 명의 연결로
 *   <li>선별 대기열에 싣기 — 방의 메시지 하나로, 받을 사람 목록을 달고
 * </ol>
 *
 * <p><b>같은 방은 한 번만 처리한다.</b> 예전에는 이 경로가 맨 앞에서 사람마다 갈라졌다 — 같은 방에
 * Omnime을 쓰는 사람이 다섯이면 본문 조회도 관문도 다섯 번이었고, 구독한 사람마다 웹훅이 따로 오는
 * Webex는 사람마다 온 웹훅이 저마다 본문을 다시 불렀다. 지금은 관문을 통과한 뒤에야 사람마다 갈라진다
 * ({@link StoreScreenedMessage}). 사람마다 다른 것은 각자의 달력이지 메시지가 아니다.
 *
 * <p>3번이 사용자 동의의 경계다. 설치 단위로 구독하는 제공자는 사용자가 고르지 않은 대화의 메시지까지
 * 보내 오므로, <b>그 방을 고른 사람에게만</b> 나눠 준다. 방 id만 같고 다른 공간(워크스페이스·길드)에
 * 있는 연동은 {@link InboundEventGateway#reaches}가 뺀다. 이 필터를 제공자 어댑터에 맡기면 제공자를 하나
 * 더 붙일 때마다 같은 규칙을 다시 구현해야 하고, 한 곳에서만 빠져도 동의한 적 없는 대화가 들어온다.
 *
 * <p><b>저장하지 않는다. 판정도 임베딩도 하지 않는다.</b> 셋 다 선별 워커가 한다. AI를 응답 안에서
 * 부르지 않는 이유는 Slack처럼 3초 안에 답해야 하는 제공자를 그 시간에 매달아 둘 수 없어서이고,
 * <b>저장까지 워커로 민 이유는 걸러 낼 메시지를 한 번도 쓰지 않기 위해서다</b> — 남의 대화를
 * 저장했다 지우면 그 순간 이미 디스크에 쓴 것이다. 이미 본 메시지의 기억도 id뿐이다.
 *
 * <p>그 대가는 유실이다. 대기열이 유일한 보관처가 되므로 워커가 죽는 사이의 메시지는 되찾을 곳이
 * 없다. 감수한 이유와 그 크기는 {@link MessageScreeningQueue}에 적어 뒀다.
 *
 * <p>중복을 막는 마지막 자리는 여전히 저장이다. 기억({@link SeenMessageMemory})이 흔들려 같은 메시지가
 * 두 번 실려도 {@code (connection_id, external_message_id)} 유니크가 두 번째를 튕긴다.
 */
@Slf4j
public class ReceiveIntegrationMessage {

    private final Map<String, InboundEventGateway> gateways;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;
    private final SeenMessageMemory seen;
    private final MessageScreeningGateway screening;
    private final Clock clock;

    public ReceiveIntegrationMessage(
            List<InboundEventGateway> gateways,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refresh,
            SeenMessageMemory seen,
            MessageScreeningGateway screening,
            Clock clock) {
        Map<String, InboundEventGateway> byProviderKey = new LinkedHashMap<>();
        gateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.gateways = Map.copyOf(byProviderKey);
        this.connections = connections;
        this.refresh = refresh;
        this.seen = seen;
        this.screening = screening;
        this.clock = clock;
    }

    public InboundEventOutcome receive(RawInboundEvent event) {
        InboundEventGateway gateway = gatewayFor(event.providerKey());

        // 핸드셰이크보다 먼저 검증한다. 확인 요청에도 서명이 실려 오고, 검증을 뒤로 미루면 누구나
        // 우리에게 아무 문자열이나 되돌려 주게 만들 수 있다.
        gateway.verify(event);

        return gateway.handshake(event).map(InboundEventOutcome::handshake).orElseGet(() -> handOff(gateway, event));
    }

    private InboundEventOutcome handOff(InboundEventGateway gateway, RawInboundEvent event) {
        int queued = 0;
        int duplicates = 0;
        int ignored = 0;
        for (InboundMessageRef ref : gateway.parse(event)) {
            RoomMessageKey key = RoomMessageKey.of(gateway.providerKey(), ref);
            if (!firstSighting(key)) {
                duplicates++;
            } else if (receiveOnce(gateway, key, ref)) {
                queued++;
            } else {
                ignored++;
            }
        }
        return InboundEventOutcome.received(queued, duplicates, ignored);
    }

    /**
     * 기억이 답하지 않으면 처음 본 것으로 읽는다. 여기서 막으면 저장소 하나가 흔들린 것으로 모든 메시지가
     * 사라지고, 통과시키면 잃는 것은 본문 조회와 관문 한 번이다 — 중복 해석은 저장의 유니크가 막는다.
     */
    private boolean firstSighting(RoomMessageKey key) {
        try {
            return seen.rememberFirstSighting(key);
        } catch (RuntimeException unavailable) {
            log.warn("seen-message memory did not answer, receiving the message anyway: {}", unavailable.toString());
            return true;
        }
    }

    /**
     * 방의 메시지 하나를 한 번 받는다.
     *
     * <p>본문을 얻지 못했거나 싣지 못했으면 기억을 지운다 — 같은 메시지가 다른 사람 몫(Webex)이나
     * 재전송(Slack)으로 다시 오면 그때 한 번 더 해 볼 수 있어야 한다. 받을 사람이 없어 버린 것은 지우지
     * 않는다. 다시 와도 답이 같다.
     */
    private boolean receiveOnce(InboundEventGateway gateway, RoomMessageKey key, InboundMessageRef ref) {
        List<IntegrationConnection> subscribers = subscribersOf(gateway, ref);
        if (subscribers.isEmpty()) {
            return false;
        }
        boolean queued = false;
        try {
            queued = fetchOnce(gateway, ref, subscribers)
                    .map(this::handOffForScreening)
                    .orElse(false);
            return queued;
        } finally {
            if (!queued) {
                forget(key);
            }
        }
    }

    /**
     * 이 메시지를 받을 사람 — 이 방을 고른, 지금 연결돼 있는 연동. 이벤트를 알려 온 계정의 연동을 맨 앞에
     * 세운다. 제공자가 방금 그 계정에게 이 메시지를 알렸으므로 본문을 읽을 수 있을 가능성이 가장 높다.
     */
    private List<IntegrationConnection> subscribersOf(InboundEventGateway gateway, InboundMessageRef ref) {
        Instant now = clock.instant();
        return connections.findAllSelectingRoom(gateway.providerKey(), ref.externalRoomId()).stream()
                .filter(connection -> connection.statusAt(now) == IntegrationConnectionStatus.CONNECTED)
                .filter(connection -> gateway.reaches(ref, connection))
                .sorted(Comparator.comparing((IntegrationConnection connection) ->
                        !connection.externalAccountId().equals(ref.externalAccountId())))
                .toList();
    }

    /**
     * 본문을 한 번 가져온다. 앞사람의 토큰이 거절되면(재동의 필요, 읽을 권한 없음) 다음 사람으로 넘어가고,
     * 거절된 사람은 받는 사람에서 뺀다 — 제공자가 읽을 수 없다고 한 사람에게 남의 토큰으로 가져온 본문을
     * 건네지 않는다.
     *
     * <p>누구의 토큰으로 불러도 답이 같은 실패(지워진 메시지, 제공자 장애)는 거기서 멈춘다. 다음 사람에게
     * 넘기면 제공자 호출만 사람 수만큼 는다. 이 실패는 이벤트 전체가 아니라 그 메시지 하나만 버린다 —
     * 요청을 실패시키면 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면 웹훅을 아예 꺼 버린다.
     */
    private Optional<ScreeningCandidate> fetchOnce(
            InboundEventGateway gateway, InboundMessageRef ref, List<IntegrationConnection> subscribers) {
        List<IntegrationConnection> recipients = new ArrayList<>(subscribers);
        for (IntegrationConnection subscriber : subscribers) {
            IntegrationConnection fresh;
            try {
                // 본문을 부르는 제공자는 토큰이 필요하다. 갱신은 갱신을 아는 쪽에 맡긴다.
                fresh = refresh.ensureFreshAccessToken(subscriber);
            } catch (IntegrationNeedsReconsentException needsReconsent) {
                // 연동은 이미 재동의 상태로 내려가 앱이 안내하고 있다. 이 사람 몫은 빼고 다음 사람으로.
                recipients.remove(subscriber);
                continue;
            }
            try {
                InboundMessage message = gateway.materialize(fresh, ref);
                return Optional.of(ScreeningCandidate.ofRoom(
                        gateway.providerKey(),
                        fresh.id(),
                        recipients.stream().map(IntegrationConnection::id).toList(),
                        message,
                        clock.instant()));
            } catch (InboundMessageDeniedException denied) {
                log.info(
                        "{} message body was denied to connection {}, trying the next subscriber",
                        gateway.providerKey(),
                        fresh.id());
                recipients.remove(subscriber);
            } catch (InboundMessageUnavailableException unavailable) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * 싣지 못하면 <b>그 메시지는 사라진다.</b> 아직 저장하지 않았으므로 되찾을 곳이 없다.
     *
     * <p>그래도 요청을 실패시키지 않는다 — 실패시키면 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면
     * 웹훅을 아예 꺼 버린다. 사용자가 고른 모든 방이 함께 조용해지는 것보다 한 건을 잃는 편이 낫다.
     *
     * <p>누가 가져왔고 몇 명에게 가는지는 남긴다. 본문도 방 id도 남기지 않는다.
     */
    private boolean handOffForScreening(ScreeningCandidate candidate) {
        try {
            screening.submit(candidate);
            log.info(
                    "message queued once for {} recipients, body fetched by connection {}",
                    candidate.recipientConnectionIds().size(),
                    candidate.fetchedByConnectionId());
            return true;
        } catch (RuntimeException notQueued) {
            log.warn("message was dropped, screening queue did not take it: {}", notQueued.toString());
            return false;
        }
    }

    private void forget(RoomMessageKey key) {
        try {
            seen.forget(key);
        } catch (RuntimeException unavailable) {
            // 지우지 못하면 같은 메시지가 하루 동안 "이미 봤다"로 버려진다. 한 건이고, 요청은 살린다.
            log.warn("seen-message memory could not forget a message: {}", unavailable.toString());
        }
    }

    private InboundEventGateway gatewayFor(String providerKey) {
        InboundEventGateway gateway = gateways.get(providerKey);
        if (gateway == null) {
            throw new IntegrationProviderNotFoundException(providerKey);
        }
        return gateway;
    }
}
