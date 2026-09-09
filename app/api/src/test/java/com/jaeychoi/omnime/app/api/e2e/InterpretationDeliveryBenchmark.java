package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * <b>해석 결과가 앱 손에 들어오기까지, 폴링과 SSE가 실제로 얼마나 다른가.</b>
 *
 * <p>앱은 지금 폴링을 쓰고 서버에는 SSE가 이미 서 있다. 어느 쪽을 쓸지는 취향이 아니라 수치로
 * 정할 일이라, 실제 HTTP · 실제 Postgres · 실제 Redis pub/sub으로 두 길을 같은 조건에서 잰다.
 *
 * <p><b>AI는 대역이다.</b> 재려는 것은 모델의 속도가 아니라 결과를 나르는 길이고, 모델은 호출마다
 * 흔들려서 그 분산이 두 길의 차이를 통째로 덮는다. {@link BenchAiConfig}가 고정 지연으로 못 박고,
 * 이 시험은 시작할 때 물린 게이트웨이가 대역인지 확인한다 — 아니면 재지 않고 멈춘다.
 *
 * <p><b>핵심 수치는 지연 자체가 아니라 전달 지체다.</b> 서버가 잡을 끝낸 시각은 DB에 남으므로,
 * "끝난 뒤 앱이 알아채기까지"를 따로 뽑을 수 있다. 그 값이 두 길이 실제로 갈리는 자리다.
 *
 * <p>기본으로 돌지 않는다({@code -Domnime.bench=true}). 몇 분이 걸리고 무엇이 옳은지를 판정하지
 * 않으므로 CI의 시험 목록에 있을 것이 아니다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2ebench"})
@Import(BenchAiConfig.class)
@EnabledIfSystemProperty(named = "omnime.bench", matches = "true")
class InterpretationDeliveryBenchmark {

    /** 한 길당 표본 수. */
    private static final int SAMPLES = Integer.getInteger("omnime.bench.samples", 20);

    /** 앱의 {@code InterpretationJobPoller}와 같은 값. 다르면 재는 것이 앱의 폴링이 아니다. */
    private static final Duration POLL_INITIAL_DELAY = Duration.ofSeconds(1);

    private static final double POLL_BACKOFF_FACTOR = 1.6;
    private static final Duration POLL_MAX_DELAY = Duration.ofSeconds(5);
    private static final Duration POLL_TOTAL_BUDGET = Duration.ofSeconds(60);

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private AiGateway aiGateway;

    @LocalServerPort
    private int port;

    private final ObjectMapper json = new ObjectMapper();

    /**
     * 표본마다 다른 문장을 보내기 위한 씨앗.
     *
     * <p><b>같은 문장을 두 번 보내면 두 번째는 재지 못한다.</b> 서버가 해석 응답을 10분 붙잡아 두므로
     * (한 방에 우리 사용자가 여럿일 때 같은 모델 호출을 아끼는 자리다) 뒤에 도는 회차가 앞 회차의
     * 답을 그대로 받아 6ms에 끝난다 — 실제로 첫 실측이 그렇게 나왔다.
     */
    private final String run = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("폴링과 SSE의 결과 전달을 같은 조건에서 재고 결과를 파일로 남긴다")
    void measureBothDeliveryPaths() throws Exception {
        assertThat(aiGateway.getClass().getName())
                .as("실제 제공자가 물려 있으면 재지 않는다. 이 실측은 밖으로 한 번도 나가지 않아야 한다")
                .contains("BenchAiConfig");

        List<Sample> polling = new ArrayList<>();
        List<Sample> sse = new ArrayList<>();

        int before = BenchAiConfig.CALLS.get();
        UUID pollingUser = newUser();
        try {
            for (int i = 0; i < SAMPLES; i++) {
                polling.add(measurePolling(pollingUser, "poll-" + i));
            }
        } finally {
            purge(pollingUser);
        }
        int pollingCalls = BenchAiConfig.CALLS.get() - before;

        UUID sseUser = newUser();
        try (EventStream stream = openStream(sseUser)) {
            stream.awaitOpen();
            for (int i = 0; i < SAMPLES; i++) {
                sse.add(measureSse(sseUser, stream, "sse-" + i));
            }
        } finally {
            purge(sseUser);
        }
        int sseCalls = BenchAiConfig.CALLS.get() - before - pollingCalls;

        assertThat(pollingCalls)
                .as("표본마다 대역을 한 번씩 불러야 한다. 적으면 캐시로 끝난 표본이 섞인 것이다")
                .isEqualTo(SAMPLES);
        assertThat(sseCalls).as("SSE 회차도 마찬가지다").isEqualTo(SAMPLES);

        Path report = Path.of(System.getProperty("omnime.bench.out", "build/bench-interpretation-delivery.json"));
        Files.createDirectories(report.getParent());
        Files.writeString(report, render(polling, sse, pollingCalls, sseCalls), StandardCharsets.UTF_8);
        System.out.println("bench written to " + report.toAbsolutePath());
    }

    /** 앱의 폴러를 그대로 흉내 낸다 — 1초에서 시작해 1.6배씩, 5초에서 멈추고, 60초에서 포기한다. */
    private Sample measurePolling(UUID userId, String label) throws Exception {
        Instant submittedAt = Instant.now();
        UUID jobId = submit(userId, label);
        int requests = 1;

        long delayMillis = POLL_INITIAL_DELAY.toMillis();
        long waited = 0;
        while (waited < POLL_TOTAL_BUDGET.toMillis()) {
            Thread.sleep(delayMillis);
            waited += delayMillis;
            requests++;
            if (isTerminal(job(userId, jobId))) {
                // 마지막 조회는 결과를 받아 온 것이라 헛것이 아니다. 접수 하나와 그 하나를 뺀다.
                return sampleOf(jobId, submittedAt, Instant.now(), requests, requests - 2);
            }
            delayMillis = Math.min((long) (delayMillis * POLL_BACKOFF_FACTOR), POLL_MAX_DELAY.toMillis());
        }
        throw new IllegalStateException("job did not finish within the poller budget: " + jobId);
    }

    /**
     * 사건이 오면 <b>한 번</b> 되묻는다. 사건은 무엇이 끝났는지만 싣고 결과의 갈래(빈손인지 실패인지,
     * 그 이유가 무엇인지)는 싣지 않으므로, 앱이 카드를 그리려면 그 한 번이 실제로 필요하다.
     * 이 확인 조회를 빼고 재면 SSE에 유리한 수를 만들어 내게 된다.
     */
    private Sample measureSse(UUID userId, EventStream stream, String label) throws Exception {
        Instant submittedAt = Instant.now();
        UUID jobId = submit(userId, label);
        stream.await(jobId, POLL_TOTAL_BUDGET);
        Instant eventAt = Instant.now();
        job(userId, jobId);
        Sample sample = sampleOf(jobId, submittedAt, Instant.now(), 2, 0);
        return sample.withEventAt(eventAt);
    }

    private Sample sampleOf(UUID jobId, Instant submittedAt, Instant observedAt, int requests, int wasted) {
        Timestamps stored = timestamps(jobId);
        return new Sample(
                jobId, submittedAt, observedAt, null, stored.createdAt(), stored.finishedAt(), requests, wasted);
    }

    private UUID submit(UUID userId, String label) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body =
                """
                {"text":"실측 표본 %s %s. 11월 12일 오후 3시 회의","objectKeys":[],"source":"TEXT"}
                """
                        .formatted(run, label);
        ResponseEntity<String> accepted = http.exchange(
                "/v1/schedule-interpretations", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        assertThat(accepted.getStatusCode().value()).isEqualTo(202);
        return UUID.fromString(read(accepted.getBody()).path("jobId").asText());
    }

    private JsonNode job(UUID userId, UUID jobId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
        ResponseEntity<String> response = http.exchange(
                "/v1/interpretation-jobs/" + jobId, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        return read(response.getBody());
    }

    private static boolean isTerminal(JsonNode job) {
        String status = job.path("status").asText("");
        return "DONE".equals(status) || "NO_SCHEDULE".equals(status) || "FAILED".equals(status);
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (IOException malformed) {
            throw new IllegalStateException(malformed);
        }
    }

    private Timestamps timestamps(UUID jobId) {
        return jdbc.queryForObject(
                "SELECT created_at, finished_at FROM interpretation_jobs WHERE id = ?",
                (rs, row) -> new Timestamps(
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("finished_at").toInstant()),
                jobId);
    }

    private EventStream openStream(UUID userId) {
        return new EventStream(
                "http://localhost:" + port + "/v1/events",
                tokenIssuer.issueAccessToken(userId).value());
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "bench-" + id.toString().substring(0, 8));
        return id;
    }

    private void purge(UUID userId) {
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    private String render(List<Sample> polling, List<Sample> sse, int pollingCalls, int sseCalls) {
        StringBuilder out = new StringBuilder();
        out.append("{\n  \"aiMinLatencyMillis\": ").append(BenchAiConfig.AI_MIN_LATENCY_MILLIS);
        out.append(",\n  \"aiMaxLatencyMillis\": ").append(BenchAiConfig.AI_MAX_LATENCY_MILLIS);
        out.append(",\n  \"samples\": ").append(SAMPLES);
        out.append(",\n  \"aiCalls\": {\"polling\": ")
                .append(pollingCalls)
                .append(", \"sse\": ")
                .append(sseCalls)
                .append("}");
        out.append(",\n  \"polling\": ").append(rows(polling));
        out.append(",\n  \"sse\": ").append(rows(sse));
        out.append("\n}\n");
        return out.toString();
    }

    private String rows(List<Sample> samples) {
        List<String> rendered = samples.stream().map(Sample::toJson).toList();
        return "[\n    " + String.join(",\n    ", rendered) + "\n  ]";
    }

    private record Timestamps(Instant createdAt, Instant finishedAt) {}

    private record Sample(
            UUID jobId,
            Instant submittedAt,
            Instant observedAt,
            Instant eventAt,
            Instant createdAt,
            Instant finishedAt,
            int requests,
            int wastedRequests) {

        Sample withEventAt(Instant at) {
            return new Sample(jobId, submittedAt, observedAt, at, createdAt, finishedAt, requests, wastedRequests);
        }

        String toJson() {
            return ("{\"jobId\":\"%s\",\"totalMillis\":%d,\"serverMillis\":%d,\"deliveryLagMillis\":%d,"
                            + "\"eventLagMillis\":%s,\"requests\":%d,\"wastedRequests\":%d}")
                    .formatted(
                            jobId,
                            Duration.between(submittedAt, observedAt).toMillis(),
                            Duration.between(createdAt, finishedAt).toMillis(),
                            Duration.between(finishedAt, observedAt).toMillis(),
                            eventAt == null
                                    ? "null"
                                    : String.valueOf(Duration.between(finishedAt, eventAt)
                                            .toMillis()),
                            requests,
                            wastedRequests);
        }
    }

    /**
     * SSE 하나를 열어 두고 잡 id별로 완료 사건을 기다린다. <b>연결은 표본마다 열지 않는다</b> —
     * 앱도 한 번 열어 두고 계속 쓰므로, 표본마다 새로 열면 재는 것이 연결 비용이 된다.
     */
    private final class EventStream implements AutoCloseable {

        private final Map<UUID, CountDownLatch> waiting = new ConcurrentHashMap<>();
        private final CountDownLatch opened = new CountDownLatch(1);
        private final Thread reader;
        private volatile boolean closed;

        private EventStream(String url, String token) {
            reader = Thread.ofPlatform().name("bench-sse").daemon(true).start(() -> consume(url, token));
        }

        void awaitOpen() throws InterruptedException {
            assertThat(opened.await(10, TimeUnit.SECONDS))
                    .as("SSE 스트림이 열리지 않았다")
                    .isTrue();
        }

        void await(UUID jobId, Duration budget) throws InterruptedException {
            CountDownLatch latch = waiting.computeIfAbsent(jobId, key -> new CountDownLatch(1));
            assertThat(latch.await(budget.toMillis(), TimeUnit.MILLISECONDS))
                    .as("완료 사건이 오지 않았다: %s", jobId)
                    .isTrue();
        }

        private void consume(String url, String token) {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "text/event-stream")
                    .GET()
                    .build();
            try {
                HttpResponse<java.io.InputStream> response =
                        client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                opened.countDown();
                try (BufferedReader lines =
                        new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while (!closed && (line = lines.readLine()) != null) {
                        if (line.startsWith("data:")) {
                            release(line.substring("data:".length()).trim());
                        }
                    }
                }
            } catch (IOException | InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        }

        private void release(String data) {
            JsonNode event = read(data);
            if (!"interpretation.completed".equals(event.path("type").asText())) {
                return;
            }
            UUID jobId = UUID.fromString(event.path("jobId").asText());
            waiting.computeIfAbsent(jobId, key -> new CountDownLatch(1)).countDown();
        }

        @Override
        public void close() {
            closed = true;
            reader.interrupt();
        }
    }
}
