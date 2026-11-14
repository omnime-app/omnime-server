package com.jaeychoi.omnime.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.notification.DevicePlatform;
import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushProvider;

/**
 * APNs와의 계약. 어느 호스트로 가는지, 어떤 헤더를 싣는지, 그리고 어떤 답을 "이 토큰은 끝났다"로
 * 읽는지를 고정한다. 셋 다 틀려도 우리 쪽에서는 아무 일도 일어나지 않은 것처럼 보인다.
 */
class ApnsPushGatewayTest {

    private static final String SANDBOX_TOKEN = "5cf1b0aa11";
    private static final String PRODUCTION_TOKEN = "9ade22bb44";
    private static final String TOPIC = "com.jaeychoi.omnime";
    private static final UUID USER_ID = UUID.randomUUID();

    private final ObjectMapper json = new ObjectMapper();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final RecordingDeviceTokenRepository deviceTokens = new RecordingDeviceTokenRepository();
    private final ApnsPushGateway gateway = new ApnsPushGateway(
            builder.build(),
            new ApnsProviderToken(
                    EcKeyPairFixture.toPem(EcKeyPairFixture.generate()),
                    "ABC1234DEF",
                    "TEAM123456",
                    Duration.ofMinutes(50),
                    new MutableClock(Instant.parse("2026-08-31T00:00:00Z")),
                    new ObjectMapper()),
            TOPIC,
            deviceTokens,
            json);

    /**
     * 개발 빌드가 받은 토큰은 sandbox 호스트로만 통한다. 운영 호스트로 보내면 {@code BadDeviceToken}만
     * 돌아오고 기기에는 아무 일도 일어나지 않는다.
     */
    @Test
    void sendsEachTokenToTheHostItsEnvironmentDemands() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        deviceTokens.add(device(PRODUCTION_TOKEN, PushEnvironment.PRODUCTION));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withSuccess());
        server.expect(requestTo("https://api.push.apple.com/3/device/" + PRODUCTION_TOKEN))
                .andRespond(withSuccess());

        gateway.send(USER_ID, PushNotification.of("일정이 잡혔어요", "내일 15시 회의"));

        server.verify();
    }

    @Test
    void carriesTheProviderTokenTopicAndPushTypeApnsRequires() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, Matchers.startsWith("bearer ")))
                .andExpect(header("apns-topic", TOPIC))
                .andExpect(header("apns-push-type", "alert"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(
                        content()
                                .json(
                                        """
                                {"aps":{"alert":{"title":"일정이 잡혔어요","body":"내일 15시 회의"},"sound":"default"},
                                 "scheduleId":"42"}
                                """))
                .andRespond(withSuccess());

        gateway.send(USER_ID, new PushNotification("일정이 잡혔어요", "내일 15시 회의", Map.of("scheduleId", "42")));

        server.verify();
    }

    /** 버튼이 붙는 알림(근무 종료 알림)은 앱이 등록해 둔 버튼 묶음 이름을 aps.category로 싣는다. */
    @Test
    void carriesTheActionsAsTheApsCategory() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andExpect(
                        content()
                                .json(
                                        """
                                {"aps":{"alert":{"title":"Omnime","body":"오늘 ‘데이’ 근무가 종료됐어요. 연장 근무를 했나요?"},
                                        "sound":"default","category":"SHIFT_OVERTIME_ASK"},
                                 "type":"shift_overtime_ask"}
                                """))
                .andRespond(withSuccess());

        gateway.send(
                USER_ID,
                new PushNotification(
                        "Omnime",
                        "오늘 ‘데이’ 근무가 종료됐어요. 연장 근무를 했나요?",
                        Map.of("type", "shift_overtime_ask"),
                        "SHIFT_OVERTIME_ASK"));

        server.verify();
    }

    /** 인증 토큰을 기기마다 새로 만들면 APNs가 20분 규칙으로 거절한다. 한 번 만든 것을 그대로 쓴다. */
    @Test
    void reusesOneProviderTokenAcrossEveryDeviceOfTheUser() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        deviceTokens.add(device(PRODUCTION_TOKEN, PushEnvironment.PRODUCTION));
        String[] authorizations = new String[2];
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andExpect(request -> authorizations[0] = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess());
        server.expect(requestTo("https://api.push.apple.com/3/device/" + PRODUCTION_TOKEN))
                .andExpect(request -> authorizations[1] = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess());

        gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        assertThat(authorizations[0]).isEqualTo(authorizations[1]);
    }

    /** 지우지 않으면 이 토큰은 발송 때마다 다시 시도되고 매번 같은 답을 받는다. */
    @Test
    void removesADeviceApnsSaysIsNoLongerValid() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"BadDeviceToken\"}"));

        gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        assertThat(deviceTokens.removed()).containsExactly(SANDBOX_TOKEN);
    }

    /** 앱을 지운 기기는 410으로 답한다. 사유 문자열이 아니라 상태 코드만으로도 판단이 서야 한다. */
    @Test
    void removesADeviceThatUninstalledTheApp() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withStatus(HttpStatus.GONE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"Unregistered\"}"));

        gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        assertThat(deviceTokens.removed()).containsExactly(SANDBOX_TOKEN);
    }

    /** 제공자가 잠깐 흔들린 것과 토큰이 죽은 것을 같이 다루면, 장애 한 번에 등록이 통째로 사라진다. */
    @Test
    void keepsTheRegistrationWhenApnsItselfIsHavingTrouble() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"ServiceUnavailable\"}"));

        gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        assertThat(deviceTokens.removed()).isEmpty();
    }

    /** 기기 하나가 실패해도 나머지에는 보낸다. 사용자 단위 포트를 둔 이유가 그것이다. */
    @Test
    void keepsSendingToTheOtherDevicesAfterOneIsRejected() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        deviceTokens.add(device(PRODUCTION_TOKEN, PushEnvironment.PRODUCTION));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"BadDeviceToken\"}"));
        server.expect(requestTo("https://api.push.apple.com/3/device/" + PRODUCTION_TOKEN))
                .andRespond(withSuccess());

        PushDelivery delivery = gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        server.verify();
        assertThat(delivery).isEqualTo(new PushDelivery(2, 1));
    }

    /** 광고성 푸시의 "도착"은 APNs가 받은 수다. 거절과 제공자 장애는 받지 않은 것으로 센다. */
    @Test
    void countsOnlyTheDevicesApnsAccepted() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"ServiceUnavailable\"}"));

        PushDelivery delivery = gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        assertThat(delivery.delivered()).isFalse();
        assertThat(delivery).isEqualTo(new PushDelivery(1, 0, 1));
    }

    // ------------------------------------------------------------------ 다시 보낼 실패와 끝난 실패

    /**
     * 응답 시간 초과는 다시 보낼 실패다 — APNs가 받았는데 답만 늦었을 수도 있지만, 일정 알림은 누락이 중복보다 나쁘다(중복은 collapse-id가
     * 덮는다). JDK HTTP 클라이언트가 읽기 시간을 넘기면 던지는 것이 {@link HttpTimeoutException}이다.
     */
    @Test
    void aReadTimeoutIsWorthRetrying() {
        assertThat(resultOf(withException(new HttpTimeoutException("request timed out"))))
                .isEqualTo(new PushDelivery(1, 0, 1));
    }

    @Test
    void aConnectionFailureIsWorthRetrying() {
        assertThat(resultOf(withException(new ConnectException("Connection refused"))))
                .isEqualTo(new PushDelivery(1, 0, 1));
    }

    /** APNs가 바쁘다(429)거나 탈이 났다(5xx)고 하면 잠시 뒤 다시 보낸다. */
    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void aBusyOrBrokenApnsIsWorthRetrying(int status) {
        assertThat(resultOf(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"TooManyRequests\"}")))
                .isEqualTo(new PushDelivery(1, 0, 1));
        assertThat(deviceTokens.removed()).isEmpty();
    }

    /** 인증 토큰이 만료됐다는 답은 캐시를 버린 뒤 다시 보내면 새 토큰으로 닿는다. */
    @Test
    void anExpiredProviderTokenIsWorthRetrying() {
        assertThat(resultOf(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"ExpiredProviderToken\"}")))
                .isEqualTo(new PushDelivery(1, 0, 1));
    }

    /** 그 밖의 4xx는 몇 번을 보내도 같은 답이다 — 끝난 실패. 토큰은 남긴다. */
    @Test
    void aMalformedRequestIsNotRetried() {
        assertThat(resultOf(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"PayloadTooLarge\"}")))
                .isEqualTo(new PushDelivery(1, 0, 0));
        assertThat(deviceTokens.removed()).isEmpty();
    }

    /** 410은 끝난 실패이고 토큰을 지운다(그대로). */
    @Test
    void anUninstalledDeviceIsNotRetriedAndItsTokenIsRemoved() {
        assertThat(resultOf(withStatus(HttpStatus.GONE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"reason\":\"Unregistered\"}")))
                .isEqualTo(new PushDelivery(1, 0, 0));
        assertThat(deviceTokens.removed()).containsExactly(SANDBOX_TOKEN);
    }

    /** 같은 알림 표식을 apns-collapse-id로 싣는다 — 다시 보낸 알림이 기기에서 앞의 것을 덮는다. */
    @Test
    void carriesTheCollapseId() {
        String collapseId = NotificationKey.inquiryAnswered(UUID.randomUUID()).collapseId();
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andExpect(header(ApnsPushGateway.COLLAPSE_ID_HEADER, collapseId))
                .andRespond(withSuccess());

        gateway.send(USER_ID, PushNotification.of("제목", "본문"), collapseId);

        server.verify();
    }

    /** 표식이 없으면 헤더도 없다. 64바이트를 넘는 값은 APNs가 요청을 통째로 거절하므로 싣지 않고 보낸다. */
    @Test
    void sendsWithoutACollapseIdWhenThereIsNoneOrItIsTooLong() {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(ExpectedCount.twice(), requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andExpect(headerDoesNotExist(ApnsPushGateway.COLLAPSE_ID_HEADER))
                .andRespond(withSuccess());

        gateway.send(USER_ID, PushNotification.of("제목", "본문"));
        gateway.send(USER_ID, PushNotification.of("제목", "본문"), "x".repeat(65));

        server.verify();
    }

    private PushDelivery resultOf(ResponseCreator response) {
        deviceTokens.add(device(SANDBOX_TOKEN, PushEnvironment.SANDBOX));
        server.expect(requestTo("https://api.sandbox.push.apple.com/3/device/" + SANDBOX_TOKEN))
                .andRespond(response);
        return gateway.send(USER_ID, PushNotification.of("제목", "본문"));
    }

    @Test
    void doesNotCallApnsWhenTheUserHasNoDevice() {
        server.expect(ExpectedCount.never(), requestTo(Matchers.startsWith("https://api")));

        PushDelivery delivery = gateway.send(USER_ID, PushNotification.of("제목", "본문"));

        server.verify();
        assertThat(delivery).isEqualTo(PushDelivery.NONE);
    }

    private static DeviceToken device(String token, PushEnvironment environment) {
        return new DeviceToken(
                UUID.randomUUID(),
                USER_ID,
                token,
                DevicePlatform.IOS,
                PushProvider.APNS,
                environment,
                Instant.parse("2026-08-01T00:00:00Z"),
                Instant.parse("2026-08-30T00:00:00Z"));
    }
}
