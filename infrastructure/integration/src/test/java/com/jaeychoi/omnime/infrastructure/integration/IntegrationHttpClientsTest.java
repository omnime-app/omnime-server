package com.jaeychoi.omnime.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

/**
 * 응답하지 않는 제공자가 요청 스레드를 붙들지 못하게 한다.
 *
 * <p>이것이 시험할 값어치가 있는 이유는 <b>빠뜨리면 아무 신호도 없기 때문이다.</b> 타임아웃이 없는
 * 클라이언트는 제공자가 멀쩡한 동안 완벽하게 동작하고, 제공자가 응답을 붙드는 날에만 화면이 영원히
 * 로딩한다. 그날은 배포 한참 뒤에 온다.
 *
 * <p>실제 값(5초·10초)이 아니라 짧은 값으로 건다. 여기서 재는 것은 <b>타임아웃이 걸려 있는가</b>이지
 * 그 값이 얼마인가가 아니고, 실제 값으로 기다리는 시험은 그 값만큼 느리다.
 */
class IntegrationHttpClientsTest {

    private static final Duration CONNECT_TIMEOUT = Duration.ofMillis(500);
    private static final Duration READ_TIMEOUT = Duration.ofMillis(300);

    /** 서버가 응답을 붙들고 있는 시간. 시험 전체가 이만큼 걸리므로 뜻이 상하지 않는 선에서 짧다. */
    private static final Duration HELD_FOR = Duration.ofMillis(1500);

    private HttpServer server;
    private CountDownLatch release;

    @BeforeEach
    void startAServerThatNeverAnswers() throws IOException {
        release = new CountDownLatch(1);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 연결은 받아 주고 응답만 주지 않는다. 죽은 제공자가 아니라 **붙들고 있는** 제공자가 이 시험의
        // 대상이다 — 연결이 아예 안 되면 어차피 빨리 끝난다.
        server.createContext("/rooms", exchange -> {
            try {
                release.await(HELD_FOR.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
    }

    @Test
    void givesUpOnAProviderThatHoldsTheResponse() {
        RestClient client = IntegrationHttpClients.create(RestClient.builder(), CONNECT_TIMEOUT, READ_TIMEOUT);

        long startedAt = System.nanoTime();
        assertThatThrownBy(() -> client.get().uri(url("/rooms")).retrieve().body(String.class))
                .isInstanceOf(ResourceAccessException.class);
        Duration waited = Duration.ofNanos(System.nanoTime() - startedAt);

        assertThat(waited)
                .as("읽기 타임아웃 안에 끝난다. 걸려 있지 않으면 이 시험은 서버가 놓아 줄 때까지 매달린다")
                .isLessThan(HELD_FOR);
    }

    /**
     * 부트가 만든 빌더는 이 모듈 밖에서도 주입된다. 거기에 설정을 얹으면 <b>남의 클라이언트까지 함께
     * 바뀐다</b> — 그래서 복제본에만 건다.
     */
    @Test
    void doesNotChangeTheBuilderItWasGiven() {
        RestClient.Builder shared = RestClient.builder();

        IntegrationHttpClients.create(shared, CONNECT_TIMEOUT, READ_TIMEOUT);

        long startedAt = System.nanoTime();
        assertThatThrownBy(
                        () -> shared.build().get().uri(url("/rooms")).retrieve().body(String.class))
                .as("원본으로 만든 클라이언트는 서버가 놓아 줄 때까지 기다린다")
                .isInstanceOf(RuntimeException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - startedAt))
                .as("타임아웃이 원본에 새어 나갔다면 이보다 훨씬 빨리 끝난다")
                .isGreaterThan(READ_TIMEOUT.multipliedBy(2));
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }
}
