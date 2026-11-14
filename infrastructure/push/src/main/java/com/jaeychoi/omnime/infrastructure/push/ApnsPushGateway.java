package com.jaeychoi.omnime.infrastructure.push;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushProvider;

import lombok.extern.slf4j.Slf4j;

/**
 * APNs로 보내는 어댑터. 도메인이 말하는 "사용자에게 보낸다"를 기기 토큰마다의 요청으로 펼치는 곳이
 * 여기다.
 *
 * <p>호스트는 토큰이 발급된 환경이 정한다. 개발 빌드의 토큰을 운영 호스트로 보내면
 * {@code BadDeviceToken}만 돌아오고 기기에는 아무 일도 일어나지 않는다.
 *
 * <p><b>실패를 둘로 가른다.</b> 연결 실패·응답 시간 초과·429·5xx·인증 토큰 만료는 잠시 뒤 다시 보내면 닿는다 — 다시 보낼
 * 실패다. 응답 시간 초과는 APNs가 받았는데 답만 늦었을 수도 있지만, 일정 알림은 누락이 중복보다 나빠 다시 보낼 쪽으로 센다(중복은
 * {@code apns-collapse-id}가 기기에서 덮는다). 그 밖의 4xx는 몇 번을 보내도 같은 답이라 끝난 실패이고, 410·{@code BadDeviceToken}·
 * {@code Unregistered}는 지금처럼 토큰을 지운다.
 *
 * <p>기기 토큰과 인증 토큰은 로그에 남기지 않는다. 요청 URL에 기기 토큰이 들어가므로 예외 메시지도
 * 그대로 찍지 않는다 — {@code ResourceAccessException}의 메시지에는 URI가 통째로 들어 있다.
 */
@Slf4j
final class ApnsPushGateway implements PushGateway {

    private static final String SANDBOX_HOST = "https://api.sandbox.push.apple.com";
    private static final String PRODUCTION_HOST = "https://api.push.apple.com";

    /** 사용자에게 보이는 알림이라는 뜻. iOS 13부터 필수 헤더다. */
    private static final String ALERT_PUSH_TYPE = "alert";

    /** 즉시 전달. 알림을 띄우는 푸시에 APNs가 허용하는 값은 10과 5뿐이다. */
    private static final String IMMEDIATE_PRIORITY = "10";

    /** APNs가 "이 토큰은 이제 없다"고 말하는 두 가지 방법. 둘 다 행을 지운다. */
    private static final String BAD_DEVICE_TOKEN = "BadDeviceToken";

    private static final String UNREGISTERED = "Unregistered";

    /** 인증 토큰이 만료됐다는 답. 우리 계산보다 제공자의 판정이 우선이라 캐시를 버린다. */
    private static final String EXPIRED_PROVIDER_TOKEN = "ExpiredProviderToken";

    /** 같은 알림을 기기에서 하나로 덮는 헤더. 64바이트까지다. */
    static final String COLLAPSE_ID_HEADER = "apns-collapse-id";

    private static final int MAX_COLLAPSE_ID_BYTES = 64;

    /** 한 기기에 보낸 결과. */
    enum DeviceResult {
        ACCEPTED,
        /** 다시 보내면 닿을 수 있다. */
        RETRYABLE,
        /** 다시 보내도 같은 답이다. */
        REJECTED
    }

    private final RestClient restClient;
    private final ApnsProviderToken providerToken;
    private final String topic;
    private final DeviceTokenRepository deviceTokens;
    private final ObjectMapper json;

    ApnsPushGateway(
            RestClient restClient,
            ApnsProviderToken providerToken,
            String topic,
            DeviceTokenRepository deviceTokens,
            ObjectMapper json) {
        this.restClient = restClient;
        this.providerToken = providerToken;
        this.topic = topic;
        this.deviceTokens = deviceTokens;
        this.json = json;
    }

    @Override
    public PushDelivery send(UUID userId, PushNotification notification) {
        return send(userId, notification, null);
    }

    /**
     * 기기 하나가 실패해도 나머지에는 보낸다. 사용자가 기기를 여럿 쓰는 것이 이 포트를 사용자 단위로
     * 둔 이유이고, 한 대의 실패로 나머지를 포기하면 그 이유가 무의미해진다.
     */
    @Override
    public PushDelivery send(UUID userId, PushNotification notification, String collapseId) {
        List<DeviceToken> devices = deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS);
        if (devices.isEmpty()) {
            return PushDelivery.NONE;
        }
        String payload = payloadOf(notification);
        String collapse = usableCollapseId(collapseId);
        int accepted = 0;
        int retryable = 0;
        for (DeviceToken device : devices) {
            switch (deliver(device, payload, collapse)) {
                case ACCEPTED -> accepted++;
                case RETRYABLE -> retryable++;
                case REJECTED -> {}
            }
        }
        return new PushDelivery(devices.size(), accepted, retryable);
    }

    /** APNs가 받는 표식만 싣는다. 길면 APNs가 요청 전체를 400으로 거절하므로 싣지 않고 보낸다. */
    private static String usableCollapseId(String collapseId) {
        if (collapseId == null || collapseId.isBlank()) {
            return null;
        }
        if (collapseId.getBytes(StandardCharsets.UTF_8).length > MAX_COLLAPSE_ID_BYTES) {
            log.warn("APNs collapse id is longer than {} bytes; sent without it", MAX_COLLAPSE_ID_BYTES);
            return null;
        }
        return collapseId;
    }

    /**
     * 연결이 안 되거나 답을 기다리다 시간이 넘으면({@link RestClientException}) 다시 보낼 실패다. 이유는 로그에만 남는다.
     */
    private DeviceResult deliver(DeviceToken device, String payload, String collapseId) {
        try {
            return restClient
                    .post()
                    .uri(URI.create(hostOf(device) + "/3/device/" + device.token()))
                    .header(HttpHeaders.AUTHORIZATION, "bearer " + providerToken.value())
                    .header("apns-topic", topic)
                    .header("apns-push-type", ALERT_PUSH_TYPE)
                    .header("apns-priority", IMMEDIATE_PRIORITY)
                    .headers(headers -> {
                        if (collapseId != null) {
                            headers.set(COLLAPSE_ID_HEADER, collapseId);
                        }
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .exchange((request, response) ->
                            handle(device, response.getStatusCode(), response.bodyTo(String.class)));
        } catch (RestClientException e) {
            // 메시지에는 요청 URI가 들어 있고 URI에는 기기 토큰이 들어 있다. 타입만 남긴다.
            log.warn(
                    "APNs delivery failed for device {} and will be retried: {}",
                    device.id(),
                    e.getClass().getSimpleName());
            return DeviceResult.RETRYABLE;
        }
    }

    private DeviceResult handle(DeviceToken device, HttpStatusCode status, String body) {
        if (status.is2xxSuccessful()) {
            log.debug("APNs accepted a notification for device {}", device.id());
            return DeviceResult.ACCEPTED;
        }

        String reason = reasonOf(body);
        if (status.value() == HttpStatus.GONE.value()
                || BAD_DEVICE_TOKEN.equals(reason)
                || UNREGISTERED.equals(reason)) {
            // 지우지 않으면 이 토큰은 발송 때마다 다시 시도되고 매번 같은 답을 받는다.
            deviceTokens.deleteByProviderAndToken(PushProvider.APNS, device.token());
            log.info(
                    "APNs rejected device {} as no longer valid ({}); the registration was removed",
                    device.id(),
                    reason);
            return DeviceResult.REJECTED;
        }
        if (EXPIRED_PROVIDER_TOKEN.equals(reason)) {
            // 캐시를 버렸으니 다음 시도는 새 인증 토큰으로 간다 — 다시 보내면 닿는다.
            providerToken.invalidate();
            log.warn("APNs refused an expired provider token for device {}; will be retried", device.id());
            return DeviceResult.RETRYABLE;
        }
        if (status.value() == HttpStatus.TOO_MANY_REQUESTS.value() || status.is5xxServerError()) {
            log.warn("APNs is unavailable for device {}: {} {}; will be retried", device.id(), status.value(), reason);
            return DeviceResult.RETRYABLE;
        }
        log.warn("APNs refused a notification for device {}: {} {}", device.id(), status.value(), reason);
        return DeviceResult.REJECTED;
    }

    /** 오류 본문은 {@code {"reason":"..."}}이다. 못 읽어도 상태 코드만으로 판단을 이어 간다. */
    private String reasonOf(String body) {
        if (body == null || body.isBlank()) {
            return "unknown";
        }
        try {
            JsonNode reason = json.readTree(body).get("reason");
            return reason == null ? "unknown" : reason.asText();
        } catch (JsonProcessingException e) {
            return "unknown";
        }
    }

    private static String hostOf(DeviceToken device) {
        return switch (device.environment()) {
            case SANDBOX -> SANDBOX_HOST;
            case PRODUCTION -> PRODUCTION_HOST;
        };
    }

    /**
     * APNs 페이로드. 화면에 뜨는 것은 {@code aps} 안에 있고, 앱이 탭을 받아 어디로 갈지 정하는 값은
     * 그 바깥의 최상위 키다. {@code aps}라는 이름은 예약돼 있어 덮어쓰지 않는다. 버튼 묶음이 있으면 {@code aps.category}에 싣는다 —
     * 앱이 그 이름으로 등록해 둔 버튼이 알림에 붙는다.
     */
    private String payloadOf(PushNotification notification) {
        ObjectNode root = json.createObjectNode();
        ObjectNode aps = root.putObject("aps");
        ObjectNode alert = aps.putObject("alert");
        alert.put("title", notification.title());
        if (notification.body() != null && !notification.body().isBlank()) {
            alert.put("body", notification.body());
        }
        aps.put("sound", "default");
        if (notification.actions() != null) {
            aps.put("category", notification.actions());
        }
        for (Map.Entry<String, String> entry : notification.data().entrySet()) {
            if (!"aps".equals(entry.getKey())) {
                root.put(entry.getKey(), entry.getValue());
            }
        }
        return root.toString();
    }
}
