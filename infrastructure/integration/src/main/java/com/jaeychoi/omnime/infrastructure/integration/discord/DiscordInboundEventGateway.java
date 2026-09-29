package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Discord Gateway가 보낸 프레임을 우리 말로 옮긴다.
 *
 * <p><b>웹훅이 아니다.</b> Discord에는 메시지를 보내 주는 HTTP 웹훅이 없고, 봇이 Gateway WebSocket에
 * 상시 접속해 있어야 메시지를 받는다({@link DiscordGatewayClient}). 그래서
 * {@code /v1/integrations/discord/events}는 열지 않는다 — 그 경로로는 아무것도 오지 않는다. 이 클래스에
 * 들어오는 {@code RawInboundEvent}는 제공자가 우리를 부른 요청이 아니라 <b>우리가 맺은 연결에서 읽은
 * 프레임</b>이다.
 *
 * <p><b>재전송이 없다.</b> Slack·Webex는 우리가 실패로 답하면 같은 이벤트를 다시 보내지만 Gateway는
 * 그러지 않는다. 그래서 여기서 예외가 나면 그 메시지는 영영 사라진다 — 이 비대칭은
 * {@code ReceiveIntegrationMessage}의 javadoc이 기대는 "실패하면 제공자가 재전송한다"가 Discord에는
 * 성립하지 않는다는 뜻이고, 그 대비는 {@link DiscordGatewayClient}가 프레임 하나의 실패를 연결과
 * 분리하는 것으로 한다.
 *
 * <p>본문은 프레임에 인라인으로 실려 온다. 그래서 {@link #materialize}가 제공자를 다시 부르지 않고,
 * {@code parse}가 읽어 둔 것을 그대로 돌려준다. 그 사이를 잇는 것이 {@link DiscordMessageBodies}다.
 *
 * <p>본문도 채널 id도 로그에 남기지 않는다. 남기는 것은 몇 개가 들어오고 왜 버려졌는지의 종류뿐이다.
 */
@Slf4j
@RequiredArgsConstructor
final class DiscordInboundEventGateway implements InboundEventGateway {

    static final String PROVIDER_KEY = "discord";

    private final ObjectMapper objectMapper;
    private final DiscordMessageBodies bodies;
    private final DiscordFrameOrigin origin;

    @Override
    public String providerKey() {
        return PROVIDER_KEY;
    }

    /**
     * <b>확인할 서명이 없다.</b> 프레임은 <b>우리가 봇 토큰으로 인증해 직접 맺은 TLS WebSocket</b>에서
     * 읽은 것이고, 그 연결에 무엇을 흘려 넣으려면 TLS를 깨야 한다. Slack·Webex의 HMAC은 "인증 없이
     * 열린 공개 엔드포인트에 아무나 요청을 넣을 수 있다"는 사실에 대한 대비인데, Gateway 프레임에는
     * 그 사실이 없으므로 Discord는 서명을 주지도 않는다.
     *
     * <p><b>그렇다고 아무것도 확인하지 않으면 안 된다.</b> 수신 경로는
     * {@code POST /v1/integrations/&#123;providerKey&#125;/events} 한 벌이고 인증 없이 열려 있어,
     * provider key만 {@code discord}로 바꾸면 그 문이 이 어댑터로 이어진다. 그대로 두면 길드 id와
     * 채널 id만 아는 사람이 우리 저장소에 아무 문장이나 넣을 수 있고 — 길드 id는 그 서버에 있는 사람
     * 누구나 안다 — 그 문장이 그대로 AI 해석으로 넘어간다.
     *
     * <p>그래서 여기서 세우는 것은 "제공자가 보냈는가"가 아니라 <b>"우리 Gateway 연결에서 읽은
     * 프레임인가"</b>다({@link DiscordFrameOrigin}). 그것이 이 제공자에게 확인할 수 있는 유일한 사실이고,
     * 확인해야 하는 사실이기도 하다.
     */
    @Override
    public void verify(RawInboundEvent event) {
        if (!origin.carriedBy(event)) {
            // 어긋난 이유는 예외 메시지에만 남기고 응답에는 싣지 않는다. 이 엔드포인트는 인증 없이
            // 열려 있어 아무나 두드릴 수 있다.
            throw new InboundEventVerificationFailedException(
                    "discord frames only arrive over the gateway connection this process holds");
        }
    }

    /** Gateway에는 주소 소유 확인이 없다. 되돌려 줄 것이 없다. */
    @Override
    public Optional<String> handshake(RawInboundEvent event) {
        return Optional.empty();
    }

    /**
     * 프레임 하나에 메시지 하나다. {@code MESSAGE_CREATE}가 아닌 것은 전부 빈 목록이다 — 제어 프레임과
     * 우리가 다루지 않는 이벤트에는 저장할 메시지가 없다.
     */
    @Override
    public List<InboundMessageRef> parse(RawInboundEvent event) {
        // 앞선 이벤트의 본문이 이 스레드에 남아 있지 않게 한다. 정상 경로에서는 이미 비어 있다.
        bodies.discard();

        DiscordGatewayFrame frame = read(event.bodyAsText());
        if (!frame.isMessageCreate()) {
            return List.of();
        }

        DiscordMessage message = readMessage(frame.d());
        if (message == null) {
            return List.of();
        }
        Optional<InboundMessageRef> ref = message.toRef();
        if (ref.isEmpty()) {
            return List.of();
        }
        bodies.carry(ref.get(), message.content());
        return List.of(ref.get());
    }

    /**
     * 같은 길드의 연동만 참이다. Discord 연동은 길드 단위이고(봇이 길드마다 들어간다), 이벤트가 가리키는
     * 계정이 그 길드 id다 — 예전에 이 길드의 연동을 전부 찾아 고른 방으로 거르던 것과 같은 사람들이다.
     */
    @Override
    public boolean reaches(InboundMessageRef ref, IntegrationConnection subscriber) {
        return ref.externalAccountId().equals(subscriber.externalAccountId());
    }

    /** 본문은 프레임에 이미 실려 왔다. 제공자를 다시 부르지 않으므로 연결도 토큰도 쓰지 않는다. */
    @Override
    public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
        String text = bodies.of(ref)
                // parse가 읽어 둔 본문이 없다는 것은 이 좌표가 이 스레드의 parse에서 나오지 않았다는 뜻이다.
                // 빈 본문을 저장하면 사용자에게는 "메시지가 들어왔는데 내용이 없다"로 보이고, Gateway에는
                // 다시 물어볼 곳이 없어 그 상태가 그대로 남는다.
                .orElseThrow(() ->
                        new IllegalStateException("discord message body was not carried from parse to materialize"));
        return new InboundMessage(ref, text);
    }

    private DiscordGatewayFrame read(String body) {
        try {
            return objectMapper.readValue(body, DiscordGatewayFrame.class);
        } catch (JsonProcessingException e) {
            // 우리가 맺은 연결에서 읽은 프레임이므로 JSON이 아닐 수 없다. 본문은 남기지 않는다.
            throw new IllegalStateException("discord gateway frame could not be read as JSON", e);
        }
    }

    private DiscordMessage readMessage(JsonNode payload) {
        if (payload == null || !payload.isObject()) {
            log.warn("discord MESSAGE_CREATE carried no message object; dropping it");
            return null;
        }
        try {
            return objectMapper.treeToValue(payload, DiscordMessage.class);
        } catch (JsonProcessingException e) {
            log.warn("discord MESSAGE_CREATE payload did not have the shape we expect; dropping it");
            return null;
        }
    }
}
