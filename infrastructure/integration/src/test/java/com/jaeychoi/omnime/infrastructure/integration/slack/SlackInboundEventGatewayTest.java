package com.jaeychoi.omnime.infrastructure.integration.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationAccountFixture;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture;

/**
 * Slack 수신 어댑터의 계약. 이 경로에는 로그인 토큰이 없으므로 신원은 서명에서만 서고, 저장까지 가는
 * 좌표가 연동 식별자와 같은 형식이어야 연동을 되찾을 수 있다. 둘 중 하나만 틀려도 증상이 조용하다 —
 * 서명이 느슨하면 아무나 우리 저장소에 메시지를 넣을 수 있고, 식별자가 어긋나면 모든 메시지가 소리 없이
 * 버려진다.
 */
class SlackInboundEventGatewayTest {

    private static final String SIGNING_SECRET = "signing-secret-1";
    private static final Instant NOW = Instant.parse("2026-08-30T12:00:00Z");

    private final SlackInboundEventGateway gateway = new SlackInboundEventGateway(
            IntegrationPropertiesFixture.properties("slack", IntegrationPropertiesFixture.slack()),
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    /** 카탈로그의 {@code provider_key}와 같아야 유스케이스가 이 어댑터를 고른다. */
    @Test
    void answersToTheSlackProviderKey() {
        assertThat(gateway.providerKey()).isEqualTo("slack");
    }

    /**
     * 서명은 <b>원문 바이트</b> 위에서 계산된다. 본문이 한 글자라도 바뀌면 같은 서명이 나오지 않아야
     * 한다 — 그렇지 않으면 서명을 그대로 베낀 요청에 아무 내용이나 실어 보낼 수 있다.
     */
    @Test
    void rejectsAnEventWhoseBodyWasChangedAfterItWasSigned() {
        String original = messageEvent("Hello world");
        String tampered = messageEvent("Hello world ");

        RawInboundEvent event = new RawInboundEvent(
                "slack", tampered.getBytes(StandardCharsets.UTF_8), signedHeaders(original, NOW, SIGNING_SECRET));

        assertThatThrownBy(() -> gateway.verify(event)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** signing secret을 모르면 서명을 만들 수 없다. 이것이 요청이 Slack에서 왔다는 유일한 근거다. */
    @Test
    void rejectsAnEventSignedWithSomeOtherSecret() {
        String body = messageEvent("Hello world");

        RawInboundEvent event = new RawInboundEvent(
                "slack", body.getBytes(StandardCharsets.UTF_8), signedHeaders(body, NOW, "not-our-signing-secret"));

        assertThatThrownBy(() -> gateway.verify(event)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /**
     * 서명은 본문과 타임스탬프만 묶으므로 한 번 가로챈 요청은 그대로 다시 보낼 수 있다. 문서가 정한 5분
     * 창이 그 재생을 막는 유일한 장치다.
     */
    @Test
    void rejectsAnEventWhoseTimestampIsOlderThanTheFiveMinuteReplayWindow() {
        String body = messageEvent("Hello world");
        Instant tooOld = NOW.minusSeconds(301);

        RawInboundEvent event = new RawInboundEvent(
                "slack", body.getBytes(StandardCharsets.UTF_8), signedHeaders(body, tooOld, SIGNING_SECRET));

        assertThatThrownBy(() -> gateway.verify(event)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** 미래 쪽도 막는다. 열어 두면 시계를 앞세운 요청이 그만큼 오래 쓸 수 있는 재생 티켓이 된다. */
    @Test
    void rejectsAnEventWhoseTimestampIsFurtherInTheFutureThanTheReplayWindow() {
        String body = messageEvent("Hello world");
        Instant tooNew = NOW.plusSeconds(301);

        RawInboundEvent event = new RawInboundEvent(
                "slack", body.getBytes(StandardCharsets.UTF_8), signedHeaders(body, tooNew, SIGNING_SECRET));

        assertThatThrownBy(() -> gateway.verify(event)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** 창 안의 요청은 통과한다. 5분을 좁게 잡으면 정상 전달까지 함께 떨어진다. */
    @Test
    void acceptsAnEventSignedInsideTheReplayWindow() {
        String body = messageEvent("Hello world");

        gateway.verify(signed(body, NOW.minusSeconds(299)));
    }

    /** 헤더 이름은 대소문자를 구분하지 않는다. 프록시나 HTTP/2 클라이언트는 소문자로 넘긴다. */
    @Test
    void acceptsSignatureHeadersWhoseNamesArrivedInLowercase() {
        String body = messageEvent("Hello world");
        Map<String, String> headers = Map.of(
                "x-slack-signature", signature(body, NOW, SIGNING_SECRET),
                "x-slack-request-timestamp", String.valueOf(NOW.getEpochSecond()));

        gateway.verify(new RawInboundEvent("slack", body.getBytes(StandardCharsets.UTF_8), headers));
    }

    /**
     * <b>설정돼 있지 않은 것과 서명이 틀린 것을 같은 실패로 답한다.</b> 배포 기본값이 꺼진 상태이고
     * 이 문은 인증 없이 열려 있으므로, 여기서 다른 예외가 나가면 서명 헤더 두 개만 붙여 두드려 본
     * 익명 호출자가 돌아온 상태 코드 하나로 이 서버에 Slack이 설정돼 있는지를 알아낸다.
     */
    @Test
    void rejectsAnEventTheSameWayWhenTheProviderIsTurnedOff() {
        SlackInboundEventGateway turnedOff = gatewayWith(IntegrationPropertiesFixture.slackDisabled());

        assertThatThrownBy(() -> turnedOff.verify(signed(messageEvent("Hello world"), NOW)))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** 확인할 비밀값이 없는 것도 검증 실패다. 우리 설정 문제라는 사실은 로그가 말한다. */
    @Test
    void rejectsAnEventTheSameWayWhenNoSigningSecretIsConfigured() {
        SlackInboundEventGateway withoutSecret = gatewayWith(IntegrationPropertiesFixture.slackWithoutSigningSecret());

        assertThatThrownBy(() -> withoutSecret.verify(signed(messageEvent("Hello world"), NOW)))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /**
     * 수신에 필요한 것은 signing secret 하나다. client id·secret·redirect uri는 OAuth 흐름의 값이므로,
     * 그것들이 비었다고 제대로 서명된 이벤트를 떨어뜨리면 안 된다.
     */
    @Test
    void verifiesAProperlySignedEventEvenWithoutTheOAuthCredentials() {
        SlackInboundEventGateway withoutCredentials =
                gatewayWith(IntegrationPropertiesFixture.slackWithoutOAuthCredentials());

        withoutCredentials.verify(signed(messageEvent("Hello world"), NOW));
    }

    /** 서명 헤더가 없으면 확인할 방법이 없다. 없는 것을 통과시키면 검증이 있으나 마나가 된다. */
    @Test
    void rejectsAnEventThatCarriesNoSignatureHeader() {
        String body = messageEvent("Hello world");
        Map<String, String> headers = Map.of("X-Slack-Request-Timestamp", String.valueOf(NOW.getEpochSecond()));

        RawInboundEvent event = new RawInboundEvent("slack", body.getBytes(StandardCharsets.UTF_8), headers);

        assertThatThrownBy(() -> gateway.verify(event)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /**
     * 주소 소유 확인. challenge를 글자 그대로 돌려주지 못하면 Slack이 이벤트 구독을 켜 주지 않아 아무
     * 메시지도 들어오지 않는다.
     */
    @Test
    void echoesTheUrlVerificationChallengeBackUnchanged() {
        String body =
                """
                {
                  "token": "Jhj5dZrVaK7ZwHHjRyZWjbDl",
                  "challenge": "3eZbrw1aBm2rZgRNFdxV2595E9CY3gmdALWMmHkvFXO7tYXAYM8P",
                  "type": "url_verification"
                }
                """;

        assertThat(gateway.handshake(signed(body, NOW)))
                .contains("3eZbrw1aBm2rZgRNFdxV2595E9CY3gmdALWMmHkvFXO7tYXAYM8P");
        assertThat(gateway.parse(signed(body, NOW))).isEmpty();
    }

    /** 실제 이벤트에는 되돌려 줄 것이 없다. 값이 있으면 유스케이스가 저장을 건너뛴다. */
    @Test
    void treatsAnEventCallbackAsSomethingToStoreRatherThanAHandshake() {
        assertThat(gateway.handshake(signed(messageEvent("Hello world"), NOW))).isEmpty();
    }

    /**
     * <b>연동을 되찾는 유일한 열쇠.</b> {@code IntegrationAccountResponse.subject()}가 {@code auth.test}로
     * 만드는 값과 한 글자라도 다르면 연동을 찾지 못해 모든 메시지가 조용히 버려진다.
     */
    @Test
    void buildsTheExternalAccountIdInTheSameShapeTheConnectionWasStoredWith() {
        String connected = IntegrationAccountFixture.slackSubject("T123ABC456", "U123ABC456");

        List<InboundMessageRef> refs = gateway.parse(signed(messageEvent("Hello world"), NOW));

        assertThat(refs).singleElement().satisfies(ref -> assertThat(ref.externalAccountId())
                .isEqualTo(connected));
    }

    /** 봇 항목이 섞여 와도 사람 설치를 고른다. 봇 id로 만든 식별자로는 어떤 연동도 찾을 수 없다. */
    @Test
    void picksTheHumanInstallationWhenTheAuthorizationsAlsoListABot() {
        String body =
                """
                {
                  "team_id": "T123ABC456",
                  "type": "event_callback",
                  "authorizations": [
                    { "team_id": "T123ABC456", "user_id": "B999BOT999", "is_bot": true },
                    { "team_id": "T123ABC456", "user_id": "U123ABC456", "is_bot": false }
                  ],
                  "event": {
                    "type": "message", "channel": "C123ABC456", "user": "U123ABC456",
                    "text": "Hello world", "ts": "1355517523.000005", "channel_type": "channel"
                  }
                }
                """;

        assertThat(gateway.parse(signed(body, NOW)))
                .singleElement()
                .satisfies(ref -> assertThat(ref.externalAccountId()).isEqualTo("T123ABC456:U123ABC456"));
    }

    /** 채널과 {@code ts}가 좌표다. {@code ts}는 중복 제거의 열쇠이므로 그대로 실어야 한다. */
    @Test
    void readsTheChannelAndTimestampAsTheMessageCoordinates() {
        assertThat(gateway.parse(signed(messageEvent("Hello world"), NOW)))
                .singleElement()
                .satisfies(ref -> {
                    assertThat(ref.externalRoomId()).isEqualTo("C123ABC456");
                    assertThat(ref.externalMessageId()).isEqualTo("1355517523.000005");
                    assertThat(ref.occurredAt()).isEqualTo(Instant.ofEpochSecond(1355517523L, 5_000L));
                    assertThat(ref.externalAuthorId()).as("쓴 사람").isEqualTo("U123ABC456");
                });
    }

    /** 본문이 이벤트에 실려 오므로 제공자를 다시 부르지 않는다. */
    @Test
    void materializesTheBodyThatArrivedInsideTheEvent() {
        RawInboundEvent event = signed(messageEvent("내일 3시에 회의"), NOW);
        InboundMessageRef ref = gateway.parse(event).getFirst();

        InboundMessage message = gateway.materialize(null, ref);

        assertThat(message.text()).isEqualTo("내일 3시에 회의");
        assertThat(message.ref()).isEqualTo(ref);
    }

    /**
     * 하위 유형이 붙은 것은 전부 버린다. 우리가 찾는 것은 사람이 쓴 일정 이야기이고, 방 관리 잡음과
     * 봇 알림은 그 안에 들어 있지 않다. 좁게 시작한다 — 버린 유형은 나중에 열 수 있지만, 사용자가
     * 동의한 적 없는 내용을 저장하고 나면 되돌리기 어렵다.
     */
    @Test
    void dropsEveryMessageSubtypeAndKeepsOnlyMessagesAPersonJustTyped() {
        assertThat(gateway.parse(signed(subtypedMessage("bot_message"), NOW)))
                .as("bot_message")
                .isEmpty();
        assertThat(gateway.parse(signed(subtypedMessage("channel_join"), NOW)))
                .as("channel_join")
                .isEmpty();
        assertThat(gateway.parse(signed(subtypedMessage("message_changed"), NOW)))
                .as("message_changed")
                .isEmpty();
        assertThat(gateway.parse(signed(subtypedMessage("message_deleted"), NOW)))
                .as("message_deleted")
                .isEmpty();
        assertThat(gateway.parse(signed(messageEvent("Hello world"), NOW))).hasSize(1);
    }

    /** 하위 유형 없이 {@code bot_id}만 달고 오는 앱 메시지가 있다. 사람이 쓴 것이 아니다. */
    @Test
    void dropsAMessageThatCarriesABotIdEvenWithoutASubtype() {
        String body =
                """
                {
                  "team_id": "T123ABC456", "type": "event_callback",
                  "authorizations": [ { "team_id": "T123ABC456", "user_id": "U123ABC456", "is_bot": false } ],
                  "event": {
                    "type": "message", "channel": "C123ABC456", "bot_id": "B123ABC456",
                    "user": "U123ABC456", "text": "build failed", "ts": "1355517523.000005"
                  }
                }
                """;

        assertThat(gateway.parse(signed(body, NOW))).isEmpty();
    }

    /**
     * 스레드 답글에는 하위 유형이 없고 {@code thread_ts}만 더 붙는다. 일정 조율은 스레드에서 오가는 일이
     * 많아 여기서 잘리면 정작 필요한 메시지가 들어오지 않는다.
     */
    @Test
    void keepsThreadRepliesBecauseTheyCarryNoSubtype() {
        String body =
                """
                {
                  "team_id": "T123ABC456", "type": "event_callback",
                  "authorizations": [ { "team_id": "T123ABC456", "user_id": "U123ABC456", "is_bot": false } ],
                  "event": {
                    "type": "message", "channel": "C123ABC456", "user": "U987654321",
                    "text": "그럼 목요일 어때요", "ts": "1355517600.000100",
                    "thread_ts": "1355517523.000005", "channel_type": "channel"
                  }
                }
                """;

        assertThat(gateway.parse(signed(body, NOW)))
                .singleElement()
                .satisfies(ref -> assertThat(ref.externalMessageId()).isEqualTo("1355517600.000100"));
    }

    /**
     * 모르는 최상위 type에 예외를 던지지 않는다. 2xx를 받지 못한 Slack은 같은 요청을 세 번 다시 보내고,
     * 그런 실패가 쌓이면 이벤트 구독 자체를 꺼 버린다 — 다룰 메시지가 없다는 것과 요청이 잘못됐다는 것은
     * 다른 말이다.
     */
    @Test
    void ignoresTopLevelTypesItDoesNotHandleInsteadOfFailingTheRequest() {
        String rateLimited =
                """
                {
                  "token": "Jhj5dZrVaK7ZwHHjRyZWjbDl", "type": "app_rate_limited",
                  "team_id": "T123ABC456", "minute_rate_limited": 1518467820, "api_app_id": "A123ABC456"
                }
                """;

        assertThat(gateway.parse(signed(rateLimited, NOW))).isEmpty();
        assertThat(gateway.handshake(signed(rateLimited, NOW))).isEmpty();
    }

    /**
     * 설치를 알 수 없으면 버린다. 계정을 추측해 저장하면 그 워크스페이스의 다른 사람 대화가 우리 저장소에
     * 남는다.
     */
    @Test
    void dropsAnEventThatNamesNoInstallationItArrivedThrough() {
        String body =
                """
                {
                  "team_id": "T123ABC456", "type": "event_callback",
                  "event": {
                    "type": "message", "channel": "C123ABC456", "user": "U123ABC456",
                    "text": "Hello world", "ts": "1355517523.000005"
                  }
                }
                """;

        assertThat(gateway.parse(signed(body, NOW))).isEmpty();
    }

    /** 문서의 message 이벤트 예제 그대로. */
    private static String messageEvent(String text) {
        return """
                {
                  "token": "XXYYZZ",
                  "team_id": "T123ABC456",
                  "api_app_id": "A123ABC456",
                  "event": {
                    "type": "message",
                    "channel": "C123ABC456",
                    "user": "U123ABC456",
                    "text": "%s",
                    "ts": "1355517523.000005",
                    "channel_type": "channel",
                    "event_ts": "1355517523.000005"
                  },
                  "type": "event_callback",
                  "authorizations": [
                    {
                      "enterprise_id": "E123ABC456",
                      "team_id": "T123ABC456",
                      "user_id": "U123ABC456",
                      "is_bot": false,
                      "is_enterprise_install": false
                    }
                  ],
                  "event_id": "Ev123ABC456",
                  "event_time": 1355517523
                }
                """
                .formatted(text);
    }

    private static String subtypedMessage(String subtype) {
        return """
                {
                  "team_id": "T123ABC456", "type": "event_callback",
                  "authorizations": [ { "team_id": "T123ABC456", "user_id": "U123ABC456", "is_bot": false } ],
                  "event": {
                    "type": "message", "subtype": "%s", "channel": "C123ABC456", "user": "U123ABC456",
                    "text": "무언가 바뀌었다", "ts": "1355517523.000005"
                  }
                }
                """
                .formatted(subtype);
    }

    /**
     * 같은 워크스페이스에서 그 채널을 고른 사람이면 이벤트에 적힌 설치의 주인이 아니어도 받는다 — Slack은
     * 이벤트 하나에 설치 하나만 적어 보내, 예전에는 나머지 사람이 조용히 빠졌다. 다른 워크스페이스의 연동은
     * 채널 id가 같아도 받지 않는다.
     */
    @Test
    void reachesSubscribersInTheSameWorkspaceOnly() {
        InboundMessageRef ref = new InboundMessageRef("T1:U1", "C1", "1355517523.000005", NOW, null);

        assertThat(gateway.reaches(ref, slackConnection("T1:U2"))).isTrue();
        assertThat(gateway.reaches(ref, slackConnection("T1:U1"))).isTrue();
        assertThat(gateway.reaches(ref, slackConnection("T2:U2"))).isFalse();
        assertThat(gateway.reaches(ref, slackConnection("T12:U1")))
                .as("앞부분이 겹쳐도 워크스페이스가 다르다")
                .isFalse();
    }

    private static IntegrationConnection slackConnection(String externalAccountId) {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "slack",
                externalAccountId,
                null,
                "회사",
                IntegrationConnectionStatus.CONNECTED,
                "xoxp-1",
                null,
                null,
                null,
                NOW,
                null,
                null,
                null);
    }

    private static SlackInboundEventGateway gatewayWith(IntegrationProperties.Provider slack) {
        return new SlackInboundEventGateway(
                IntegrationPropertiesFixture.properties("slack", slack),
                new ObjectMapper(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static RawInboundEvent signed(String body, Instant sentAt) {
        return new RawInboundEvent(
                "slack", body.getBytes(StandardCharsets.UTF_8), signedHeaders(body, sentAt, SIGNING_SECRET));
    }

    private static Map<String, String> signedHeaders(String body, Instant sentAt, String secret) {
        return Map.of(
                "X-Slack-Signature",
                signature(body, sentAt, secret),
                "X-Slack-Request-Timestamp",
                String.valueOf(sentAt.getEpochSecond()));
    }

    /** 문서가 정한 그대로 만든다: {@code v0=} + HMAC-SHA256(secret, {@code v0:{ts}:{body}})의 hex digest. */
    private static String signature(String body, Instant sentAt, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest =
                    mac.doFinal(("v0:" + sentAt.getEpochSecond() + ":" + body).getBytes(StandardCharsets.UTF_8));
            return "v0=" + HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign the test body", e);
        }
    }
}
