package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.sun.net.httpserver.HttpServer;

/**
 * 제공자가 답을 붙들 때 해석 워커가 함께 멈추지 않는지. 이 기계 안에서만 도는 서버에 건다 — 늦게 답하는
 * 제공자를 흉내 내려면 실제 소켓이 있어야 읽기 제한이 걸린다.
 */
class AiClientTimeoutTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    /** 제한에 걸린 것은 연결 실패와 같이 다룬다 — 그래야 보조 제공자로 넘어간다. */
    @Test
    void givesUpOnAProviderThatHoldsTheAnswerAndLetsTheFallbackTakeOver() throws Exception {
        String baseUrl = providerAnsweringAfter(Duration.ofSeconds(2));
        OpenAiCompatibleClient client = client(baseUrl, Duration.ofMillis(200));

        long started = System.nanoTime();
        assertThatThrownBy(() -> client.generate(new AiRequest("system", "내일 3시 미팅", List.of())))
                .isInstanceOf(RetryableAiException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void answersNormallyWithinTheLimit() throws Exception {
        String baseUrl = providerAnsweringAfter(Duration.ZERO);
        OpenAiCompatibleClient client = client(baseUrl, Duration.ofSeconds(5));

        assertThat(client.generate(new AiRequest("system", "내일 3시 미팅", List.of()))
                        .content())
                .isEqualTo("{}");
    }

    /** 값을 적지 않은 제공자도 제한 없이 두지 않는다. */
    @Test
    void anUnsetLimitFallsBackToADefault() {
        AiProperties.Provider unset = new AiProperties.Provider(null, "key", "m", true, null, null, null, null);

        assertThat(unset.connectTimeoutOrDefault()).isEqualTo(Duration.ofSeconds(5));
        assertThat(unset.readTimeoutOrDefault()).isEqualTo(Duration.ofSeconds(20));
    }

    private OpenAiCompatibleClient client(String baseUrl, Duration readTimeout) {
        AiProperties.Provider provider = new AiProperties.Provider(
                baseUrl, "key-1", "openai/gpt-4.1-mini", true, null, null, Duration.ofSeconds(1), readTimeout);
        return new OpenAiCompatibleClient(
                AiConfiguration.withTimeouts(RestClient.builder(), provider), provider, "Provider");
    }

    private String providerAnsweringAfter(Duration delay) throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try {
                Thread.sleep(delay.toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{\"choices\":[{\"message\":{\"content\":\"{}\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            try {
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } catch (IOException clientGaveUp) {
                // 클라이언트가 이미 끊었다. 이 시험이 바라던 일이다.
            }
        });
        server.start();
        return "http://" + server.getAddress().getHostString() + ":"
                + server.getAddress().getPort() + "/v1";
    }
}
