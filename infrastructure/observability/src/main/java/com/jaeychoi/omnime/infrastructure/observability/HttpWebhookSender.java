package com.jaeychoi.omnime.infrastructure.observability;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * JDK {@link HttpClient}로 운영 채널의 웹훅을 부른다. Spring의 {@code RestClient}를 쓰지 않는 것은
 * 이 클래스를 만드는 쪽이 Spring이 아니라 Logback이기 때문이다 — 컨테이너가 아직 없거나 이미 닫힌
 * 시점에도 로그는 난다.
 *
 * <p>타임아웃을 짧게 잡는다. 채널이 느릴 때 알림 스레드가 오래 잡혀 있으면 그 뒤의 알림이 큐에서
 * 밀려 버려지는데, 알림 하나를 끝까지 보내는 것보다 다음 알림을 받는 쪽이 중요하다.
 */
final class HttpWebhookSender implements WebhookSender {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final URI webhookUrl;

    HttpWebhookSender(String webhookUrl) {
        this.webhookUrl = URI.create(webhookUrl);
    }

    @Override
    public void send(String jsonBody) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(webhookUrl)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            // 본문에 웹훅 URL이 섞이지 않게 상태 코드만 올린다. 429(속도 제한)도 다시 보내지 않고 버린다 — 다음 알림이 더 중요하다.
            throw new IOException("alert webhook rejected the alert with status " + response.statusCode());
        }
    }
}
