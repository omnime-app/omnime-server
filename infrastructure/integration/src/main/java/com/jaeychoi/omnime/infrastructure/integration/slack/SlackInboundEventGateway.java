package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

import lombok.extern.slf4j.Slf4j;

/**
 * Slack Events API가 보내는 웹훅을 우리 말로 옮긴다.
 *
 * <p>Slack은 <b>앱 단위</b>로 구독한다. 방마다 등록할 것이 없으므로 {@code MessageSubscriptionGateway}를
 * 구현하지 않는다 — 아무것도 등록하지 않는 {@code NoMessageSubscriptions}가 Slack에 대해서는 영구적으로
 * 올바른 동작이다. 대신 고르지 않은 방의 메시지까지 들어오는데, 그 필터는 어댑터가 아니라
 * {@code ReceiveIntegrationMessage}가 한 곳에서 건다.
 *
 * <p>본문이 {@code event.text}에 인라인으로 실려 온다. 그래서 {@code materialize}가 제공자를 다시 부르지
 * 않는다 — {@code parse}가 읽어 둔 본문을 그대로 돌려준다. 그 사이를 잇는 것이 아래 {@code texts}이고,
 * 요청 하나를 처리하는 동안만 산다.
 *
 * <p>본문도 채널 id도 로그에 남기지 않는다. 남기는 것은 몇 개가 들어오고 왜 버려졌는지의 종류뿐이다.
 */
@Slf4j
final class SlackInboundEventGateway implements InboundEventGateway {

    static final String PROVIDER_KEY = "slack";

    /**
     * {@code parse}와 {@code materialize} 사이에만 필요한 본문. {@code InboundMessageRef}는 좌표만 담는
     * 계약이라 본문을 실을 자리가 없고, Slack에는 나중에 본문을 다시 물을 곳이 없다 — 그 둘 사이를 잇는
     * 방법은 잠깐 들고 있는 것뿐이다.
     *
     * <p>같은 요청 안에서 곧바로 소비되므로 수명은 아주 짧다. 그래도 시간과 개수 양쪽에 상한을 둔다 —
     * 고르지 않은 방이나 이미 받은 메시지라 {@code materialize}까지 가지 않는 항목이 늘 생기고, 그것들이
     * 사용자 본문인 채로 쌓이면 안 된다. 읽을 때 지우지 않는 이유는 {@code materialize}가 실패로 끝나
     * 재전송을 받을 때 같은 좌표를 다시 읽을 수 있어서다.
     */
    private static final Duration TEXT_RETENTION = Duration.ofMinutes(1);

    private static final int MAX_PENDING_TEXTS = 1_000;

    private final IntegrationProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Cache<String, String> texts;

    SlackInboundEventGateway(IntegrationProperties properties, ObjectMapper objectMapper, Clock clock) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.texts = Caffeine.newBuilder()
                .maximumSize(MAX_PENDING_TEXTS)
                .expireAfterWrite(TEXT_RETENTION)
                .build();
    }

    @Override
    public String providerKey() {
        return PROVIDER_KEY;
    }

    @Override
    public void verify(RawInboundEvent event) {
        SlackRequestSignature.of(event).verify(event.body(), signingSecret(), clock.instant());
    }

    /**
     * <b>설정되지 않은 것과 서명이 틀린 것을 같은 실패로 다룬다.</b> 이 문은 인증 없이 열려 있어 누구나
     * 두드릴 수 있으므로, 둘을 가르면 헤더 두 개만 붙여 본 익명 호출자가 돌아온 상태 코드 하나로 이
     * 서버에 Slack이 설정돼 있는지를 알아낸다. 설정을 고칠 수 있는 사람은 응답이 아니라 로그를 본다.
     */
    private String signingSecret() {
        return properties
                .signingSecret(PROVIDER_KEY)
                .orElseThrow(() -> new InboundEventVerificationFailedException(
                        "slack is not configured to receive events; no signing secret to verify with"));
    }

    @Override
    public Optional<String> handshake(RawInboundEvent event) {
        return payloadOf(event).handshakeChallenge();
    }

    @Override
    public List<InboundMessageRef> parse(RawInboundEvent event) {
        SlackEventPayload payload = payloadOf(event);
        if (!payload.isEventCallback()) {
            if (payload.isRateLimited()) {
                // 우리가 한도를 넘겨 Slack이 전달을 버렸다. 재전송이 없으므로 그 메시지는 영영 오지 않는다.
                log.warn("slack dropped events for this app: the events rate limit was exceeded");
            }
            return List.of();
        }
        if (payload.event() == null) {
            return List.of();
        }

        Optional<String> externalAccountId = payload.externalAccountId();
        if (externalAccountId.isEmpty()) {
            // 이 이벤트가 어느 설치로 왔는지 모르면 연동을 되찾을 수 없다. 계정을 추측해 저장하면 다른
            // 사용자의 대화가 남을 수 있으므로 버린다.
            log.warn("slack event carried no usable authorization; dropping it");
            return List.of();
        }

        Optional<InboundMessageRef> ref = payload.event().toRef(externalAccountId.get());
        if (ref.isEmpty()) {
            return List.of();
        }
        texts.put(key(ref.get()), payload.event().text());
        return List.of(ref.get());
    }

    /**
     * 같은 워크스페이스의 연동만 참이다. 연동 계정은 {@code team_id:user_id}이고(설치 단위), 이벤트가
     * 가리키는 계정도 같은 모양이라 앞의 {@code team_id}를 견준다.
     *
     * <p>채널 id가 Slack 전체에서 유일하다는 약속을 문서에서 찾지 못했다. 그래서 채널 id만 같다고 다른
     * 워크스페이스의 연동에게 나눠 주지 않는다 — 워크스페이스 사이에 공유된 채널(Slack Connect)은 이
     * 이벤트가 온 설치의 워크스페이스 쪽 사람만 받는다.
     *
     * <p>Slack은 이벤트 하나에 설치 하나만 적어 보낸다. 그래서 예전에는 같은 워크스페이스에서 같은 채널을
     * 고른 다른 사람이 그 메시지를 받지 못했다. 방에서 출발해 여기서 워크스페이스로 좁히면 그 사람들도
     * 받는다.
     */
    @Override
    public boolean reaches(InboundMessageRef ref, IntegrationConnection subscriber) {
        return workspaceOf(ref.externalAccountId()).equals(workspaceOf(subscriber.externalAccountId()));
    }

    /** {@code team_id:user_id}의 앞부분. 모양이 어긋난 값은 통째로 견줘, 같은 값끼리만 맞는다. */
    private static String workspaceOf(String externalAccountId) {
        int separator = externalAccountId.indexOf(':');
        return separator < 0 ? externalAccountId : externalAccountId.substring(0, separator);
    }

    /** 본문은 이벤트에 이미 실려 왔다. 제공자를 다시 부르지 않으므로 연결도 토큰도 쓰지 않는다. */
    @Override
    public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
        String text = texts.getIfPresent(key(ref));
        if (text == null) {
            // parse가 읽어 둔 본문이 사라졌다는 뜻이고, 그러려면 한 요청을 처리하는 데 1분이 걸려야 한다 —
            // Slack의 3초 예산은 이미 한참 전에 지났다. 빈 본문을 저장하는 것보다 실패해서 재전송받는 편이
            // 낫다.
            throw new IllegalStateException("slack message body was no longer available when materializing it");
        }
        return new InboundMessage(ref, text);
    }

    private SlackEventPayload payloadOf(RawInboundEvent event) {
        try {
            return objectMapper.readValue(event.bodyAsText(), SlackEventPayload.class);
        } catch (JsonProcessingException e) {
            // 서명이 이미 통과했으니 Slack이 보낸 것은 맞다. 본문은 남기지 않는다.
            throw new IllegalStateException("slack event body could not be read as JSON", e);
        }
    }

    /** 좌표 하나를 가리키는 열쇠. 채널 안에서 {@code ts}가 유일하다. */
    private static String key(InboundMessageRef ref) {
        return ref.externalRoomId() + ":" + ref.externalMessageId();
    }
}
