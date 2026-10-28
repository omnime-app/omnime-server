package com.jaeychoi.omnime.infrastructure.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

/**
 * 실제 HTTP로 PATCH가 나가는가. 다른 시험은 서버를 흉내 내어 연결 방식을 지나치지 않는다 — HttpURLConnection 기반 연결이
 * PATCH를 못 보내 운영에서 "생각 중"이 끝나지 않았던 일(2026-10-29)이 다시 나지 않게.
 */
class OpsHttpClientTest {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendsPatchOverTheWire() throws Exception {
        AtomicReference<String> method = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            method.set(exchange.getRequestMethod());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        RestClient api = OpsConfiguration.client(RestClient.builder(), new OpsProperties("", "", "", "", base))
                .build();

        api.patch()
                .uri("/webhooks/{app}/{token}/messages/@original", "app", "token")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"content\":\"ok\"}")
                .retrieve()
                .toBodilessEntity();

        assertThat(method.get()).isEqualTo("PATCH");
    }
}
