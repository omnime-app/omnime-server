package com.jaeychoi.omnime.app.api.e2e;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 탈퇴 슬라이스를 실제 HTTP · 실제 Postgres · 실제 Redis로 두드리는 E2E의 공통 바탕.
 * {@code PushE2ESupport}에서 필요한 것만 가져왔다.
 *
 * <p><b>Postgres와 Redis는 이 시험이 직접 띄운다.</b> 개발 기계의 공유 컨테이너에 붙으면 다른
 * 작업과 같은 자리를 쓰게 되고, CI에는 그 자원이 아예 없다.
 *
 * <p>{@code test} 위에 겹쳐 켜는 이유는 로그 설정에 있다. {@code logback-spring.xml}은 파일
 * appender를 {@code dev|prod|test}에서만 붙이고 logback 컨텍스트는 JVM에 하나뿐이라, 이 프로파일만
 * 켜면 뒤이어 도는 {@code LogbackFileAppenderTest}가 appender를 잃는다.
 *
 * <p>외부로 나가는 호출은 하나도 만들지 않는다. 워커가 꺼져 있어 AI를 부르는 경로가 없고, 발송은
 * {@link RecordingPushGateway}가 받는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2ewithdraw"})
@Import(WithdrawE2EConfig.class)
abstract class WithdrawE2ESupport {

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    protected TestRestTemplate http;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected TokenIssuer tokenIssuer;

    /** 탈퇴 정리가 제공자에게 무엇을 폐기하려 했는지. 실제 요청은 나가지 않는다. */
    @Autowired
    protected RecordingOAuthGateway oauth;

    /**
     * 심어 둔 것을 통째로 치운다. {@code users} 행 하나를 지우면 딸린 표가 CASCADE로 함께 사라진다 —
     * 탈퇴가 그 방식을 쓰지 않는 이유가 그것이고, 뒷정리에는 오히려 그 편이 맞다.
     */
    protected void purge(UUID userId) {
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    protected UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    protected String accessTokenFor(UUID userId) {
        return tokenIssuer.issueAccessToken(userId).value();
    }

    protected HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    protected ResponseEntity<String> get(String path, HttpHeaders headers) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    protected ResponseEntity<String> delete(String path, HttpHeaders headers) {
        return http.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), String.class);
    }

    protected ResponseEntity<String> post(String path, HttpHeaders headers, String body) {
        HttpHeaders sent = new HttpHeaders();
        sent.addAll(headers);
        if (sent.getContentType() == null) {
            sent.setContentType(MediaType.APPLICATION_JSON);
        }
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, sent), String.class);
    }

    /**
     * Redis pub/sub은 비동기라 발행이 돌아온 뒤에도 구독자가 아직 안 받았을 수 있다. 조건이 참이
     * 될 때까지 짧게 되묻는다 — 고정 대기를 쓰면 느린 날에 깨지고 빠른 날에 느려진다.
     */
    protected static void awaitUntil(Duration timeout, BooleanSupplier condition) {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
        if (!condition.getAsBoolean()) {
            throw new AssertionError("condition did not become true within " + timeout);
        }
    }

    /**
     * 조건이 <b>끝까지 거짓인지</b>를 본다. 참이 되기를 기다리는 것과 방향이 반대라 같은 대기를 쓸 수
     * 없다 — "아무 일도 일어나지 않았다"는 기다려 봐야만 알 수 있다.
     */
    protected static void awaitStaysFalse(Duration duration, BooleanSupplier condition) {
        Instant deadline = Instant.now().plus(duration);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                throw new AssertionError("condition became true within " + duration);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
    }
}
