package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageDeniedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageUnavailableException;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Webex가 보낸 웹훅 요청을 우리 말로 옮긴다.
 *
 * <p><b>서명 키가 웹훅마다 다르다.</b> 앱 전역 비밀값을 쓰는 제공자와 달리 Webex는 웹훅을 만들 때
 * 우리가 넘긴 {@code secret}으로 서명한다. 그래서 검증은 본문에서 웹훅 id를 읽어 그 등록을 찾고, 거기
 * 저장해 둔 비밀값을 꺼내는 것으로 시작한다 — 모르는 웹훅이 보낸 요청은 검증할 열쇠가 없으므로 그
 * 자체로 실패다.
 *
 * <p>해시는 {@link RawInboundEvent#body() 원문 바이트} 위에서
 * 계산한다. 한 번 파싱해 다시 직렬화하면 공백이나 키 순서 하나 차이로 HMAC이 어긋난다.
 *
 * <p>핸드셰이크가 없다. Webex는 주소 소유를 확인하지 않고 등록 즉시 보내기 시작하므로 되돌려 줄 것이
 * 없다.
 *
 * <p><b>페이로드에 본문이 없다.</b> {@code data}에 오는 것은 메시지 id뿐이다 — 방 메시지가 암호화돼
 * 있어 Webex가 우리 토큰 없이 복호화하지 못한다. 그래서 {@link #materialize}가 {@code
 * GET /v1/messages/&#123;id&#125;}를 한 번 더 부른다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class WebexInboundEventGateway implements InboundEventGateway {

    static final String PROVIDER_KEY = "webex";

    private static final String SIGNATURE_HEADER = "X-Spark-Signature";
    private static final String HMAC_ALGORITHM = "HmacSHA1";

    private final RestClient restClient;
    private final IntegrationProperties properties;
    private final MessageSubscriptionRepository subscriptions;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Override
    public String providerKey() {
        return PROVIDER_KEY;
    }

    /**
     * 어긋난 이유는 예외 메시지에만 남기고 응답에는 싣지 않는다. 이 엔드포인트는 인증 없이 열려 있어
     * 아무나 두드릴 수 있고, 실패 사유를 되돌려 주면 서명을 맞춰 보는 실마리가 된다.
     */
    @Override
    public void verify(RawInboundEvent event) {
        String signature = event.header(SIGNATURE_HEADER)
                .orElseThrow(() -> new InboundEventVerificationFailedException(
                        "webex event arrived without an " + SIGNATURE_HEADER + " header"));

        WebexWebhookEvent payload = read(event.bodyAsText());
        if (payload.id() == null || payload.id().isBlank()) {
            throw new InboundEventVerificationFailedException("webex event does not name the webhook that sent it");
        }
        MessageSubscription subscription = subscriptions
                .findByExternalSubscriptionId(payload.id())
                .orElseThrow(() -> new InboundEventVerificationFailedException(
                        "webex event came from a webhook we did not register"));

        String expected = sign(event.body(), subscription.secret());
        // 상수 시간 비교. 바이트를 하나씩 비교하고 첫 불일치에서 멈추면 걸린 시간이 "몇 글자까지
        // 맞았는지"를 알려 주고, 그것을 반복하면 서명을 한 글자씩 맞춰 나갈 수 있다.
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                signature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
            throw new InboundEventVerificationFailedException("webex signature did not match the request body");
        }
    }

    /** Webex는 주소 소유를 확인하지 않는다. 되돌려 줄 것이 없다. */
    @Override
    public Optional<String> handshake(RawInboundEvent event) {
        return Optional.empty();
    }

    /**
     * 알림 하나에 메시지 하나다. 우리가 다루지 않는 종류(수정·삭제, 메시지가 아닌 리소스)는 빈 목록이다.
     *
     * <p>{@code createdBy}를 계정으로 삼는다. 그것이 이 웹훅을 만든 사람, 곧 이 이벤트가 우리에게 오게
     * 만든 연동 계정이다 — 메시지를 쓴 사람({@code data.personId})이 아니다. 남이 쓴 메시지도 우리가
     * 고른 방에 있으면 받아야 하므로 둘을 헷갈리면 우리 계정이 쓴 것만 저장된다.
     */
    @Override
    public List<InboundMessageRef> parse(RawInboundEvent event) {
        WebexWebhookEvent payload = read(event.bodyAsText());
        if (!payload.isNewMessage()) {
            return List.of();
        }
        if (!payload.isUsable()) {
            log.warn("webex event for a new message did not carry the ids we need");
            return List.of();
        }
        return List.of(new InboundMessageRef(
                payload.createdBy(),
                payload.data().roomId(),
                payload.data().id(),
                payload.data().created() != null ? payload.data().created() : clock.instant(),
                payload.data().personId()));
    }

    /**
     * 방 id가 Webex 전체에서 유일하다({@code ciscospark://.../ROOM/<uuid>}를 담은 값). 그 방을 고른 연동이면
     * 누구든 같은 방이다. 이 이벤트를 만든 웹훅의 주인이 아니어도 된다 — Webex는 구독한 사람마다 웹훅을
     * 따로 보내므로, 처음 도착한 한 통으로 그 방을 고른 사람 모두의 몫을 받고 나머지는 버린다.
     */
    @Override
    public boolean reaches(InboundMessageRef ref, IntegrationConnection subscriber) {
        return true;
    }

    /**
     * 본문을 사용자 토큰으로 받아 온다({@code spark:messages_read}). 호출자가 갱신을 마친 연결을 넘기므로
     * 여기서 토큰을 더 손보지 않는다.
     *
     * <p>어떤 실패도 이벤트 전체를 실패시키지 않는다. 요청을 실패로 돌려주면 Webex가 그것을 전달 실패로
     * 세고, 5분에 100번이 쌓이면 웹훅을 아예 꺼 버린다(자동 복구 없음). 메시지 하나를 살리려다 그 연동의
     * 수신 전체를 잃는 것은 남는 장사가 아니다.
     *
     * <p>지워진 메시지(404)와 제공자가 잠깐 흔들린 것(5xx)을 나누지 않는 이유는 재시도할 곳이 없기
     * 때문이다 — 큐도 배치도 없는 지금 두 경우의 결말은 "이 메시지의 본문은 없다"로 같다.
     *
     * <p><b>401·403만 따로 가른다</b>({@link InboundMessageDeniedException}). 그것은 메시지가 없다는 말이
     * 아니라 이 토큰으로는 읽을 수 없다는 말이라, 같은 방을 고른 다음 사람의 토큰으로 다시 부를 수 있다.
     * 재동의로 내리지는 않는다. 그 전이는 {@code ListIntegrationRooms}가 이미 갖고 있고 앱이 목록을 열 때
     * 같은 토큰으로 같은 답을 받는다 — 두 곳에서 하면 한쪽만 고쳐진다.
     */
    @Override
    public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
        // 설정이 비어 있어도 요청 자체를 500으로 떨어뜨리지 않는다. 이 문은 인증 없이 열려 있고,
        // 던진 예외가 그대로 올라가면 익명 호출자가 상태 코드로 설정 상태를 읽는다. 우리 설정 문제라는
        // 사실은 로그가 말한다.
        String messageUrl = properties.messageUrl(PROVIDER_KEY).orElseThrow(() -> {
            log.warn("webex message-url is not configured; the body of this message cannot be fetched");
            return new InboundMessageUnavailableException("webex message-url is not configured");
        });

        WebexMessage message;
        try {
            message = restClient
                    .get()
                    .uri(messageUrl, Map.of("messageId", ref.externalMessageId()))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.accessToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(WebexMessage.class);
        } catch (RestClientResponseException e) {
            log.warn("webex message endpoint answered {}", e.getStatusCode().value());
            if (e.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
                    || e.getStatusCode().isSameCodeAs(HttpStatus.FORBIDDEN)) {
                throw new InboundMessageDeniedException(
                        "webex message endpoint denied this connection with "
                                + e.getStatusCode().value(),
                        e);
            }
            throw new InboundMessageUnavailableException(
                    "webex message endpoint answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new InboundMessageUnavailableException("webex message endpoint could not be reached", e);
        }
        if (message == null) {
            throw new InboundMessageUnavailableException("webex message endpoint answered with no body");
        }
        // 첨부만 있는 메시지는 text가 없다. 빈 본문으로 두면 그 사실이 그대로 남는다.
        return new InboundMessage(ref, message.text() == null ? "" : message.text());
    }

    private WebexWebhookEvent read(String body) {
        try {
            return objectMapper.readValue(body, WebexWebhookEvent.class);
        } catch (Exception e) {
            throw new InboundEventVerificationFailedException("webex event body could not be read", e);
        }
    }

    private static String sign(byte[] body, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            // 접두사 없는 순수 소문자 hex다. sha1= 을 붙이는 제공자와 다르다.
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA1 is required to verify webex events", e);
        }
    }
}
