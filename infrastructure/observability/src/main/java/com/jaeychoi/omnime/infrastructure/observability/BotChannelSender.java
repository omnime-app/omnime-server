package com.jaeychoi.omnime.infrastructure.observability;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 운영 봇으로 운영 채널의 방에 올린다. 웹훅과 달리 누를 수 있는 버튼을 달 수 있다. 토큰과 주소가 예외 글에 섞이지 않게 상태 코드만
 * 올린다.
 */
final class BotChannelSender implements WebhookSender {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final URI messages;
    private final String authorization;

    BotChannelSender(String apiBaseUrl, String botToken, String channelId) {
        this.messages = URI.create(apiBaseUrl.replaceAll("/+$", "") + "/channels/" + channelId + "/messages");
        this.authorization = "Bot " + botToken;
    }

    @Override
    public void send(String jsonBody) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(messages)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("ops bot rejected the alert with status " + response.statusCode());
        }
    }
}
