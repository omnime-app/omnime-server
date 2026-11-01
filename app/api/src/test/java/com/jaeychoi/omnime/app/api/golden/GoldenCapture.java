package com.jaeychoi.omnime.app.api.golden;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 응답 대조(설계 14절 L4)의 뽑기. 일회용 데이터베이스에 운영 모양 고정 데이터를 넣고 서버를 띄운 채, 회원 여덟마다 {@link GoldenReads}의 앱 읽기(GET·읽기만 하는 POST)와 Omni 읽기
 * 도구를 불러 JSON 파일로 남긴다. 비교는 {@link GoldenCompare}가 한다.
 *
 * <p><b>평소 시험에서는 돌지 않는다</b> — {@code -Domnime.golden.out=<폴더>}일 때만({@code ./gradlew :app:api:goldenCapture}). 바깥 AI는 부르지
 * 않는다: 모델·판정·임베딩을 부르면 터지는 대역으로 바꿨고, Omni 도구는 모델 없이 도구 관문으로 바로 부른다. 워커는 {@code test} 프로필이 끈다 — 뽑는 동안 정기
 * 작업이 고정 데이터를 바꾸지 않는다.
 *
 * <p>파일: {@code meta.json}(기준일·뽑은 때), {@code http/<회원>/<이름>.json}({@code status}·{@code body}),
 * {@code omni/<회원>/<이름>.json}({@code outcome}·{@code content}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(GoldenCapture.NoOutsideAi.class)
@EnabledIfSystemProperty(named = GoldenCapture.OUT, matches = ".+")
class GoldenCapture {

    static final String OUT = "omnime.golden.out";
    static final String ANCHOR = "omnime.golden.anchor";
    static final String LABEL = "omnime.golden.label";

    /**
     * 빈 데이터베이스에서 시작한다 — 고정 데이터는 {@link ProdShapeWorld#SCHEMA_VERSION} 스키마의 것이라, 재설계 PR 가지에서 끝까지 올린 DB에 넣으면
     * 지운 칸에서 INSERT가 터진다. 기준 버전까지 → 고정 데이터 → 끝까지(L1과 같은 {@link ProdShapeWorld#loadAtBaselineThenMigrate}) 뒤에 스프링이 뜬다.
     */
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final LocalDate ANCHOR_DAY = System.getProperty(ANCHOR, "").isBlank()
            ? ProdShapeWorld.today()
            : LocalDate.parse(System.getProperty(ANCHOR));

    static {
        // 평소 시험(뽑기 꺼짐)에서는 컨테이너도 세계도 만들지 않는다.
        if (!System.getProperty(OUT, "").isBlank()) {
            POSTGRES.start();
            REDIS.start();
            ProdShapeWorld.loadAtBaselineThenMigrate(
                    POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), ANCHOR_DAY);
        }
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    /** 바깥 AI를 부르면 뽑기가 멈춘다 — 대조는 돈을 쓰지 않는다. */
    @TestConfiguration
    static class NoOutsideAi {

        @Bean
        @Primary
        AgentModel refusingAgentModel() {
            return request -> {
                throw new IllegalStateException("golden capture must not call the agent model");
            };
        }

        @Bean
        @Primary
        DecisionGateway refusingDecisionGateway() {
            return request -> {
                throw new IllegalStateException("golden capture must not call the decision model");
            };
        }

        @Bean
        @Primary
        EmbeddingGateway refusingEmbeddingGateway() {
            return new EmbeddingGateway() {
                @Override
                public String model() {
                    return "golden-refusing";
                }

                @Override
                public List<List<Float>> embedAll(
                        List<String> texts, com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole role) {
                    throw new IllegalStateException("golden capture must not embed");
                }
            };
        }
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private ToolGate agentToolGate;

    @Autowired
    private ConversationRefs conversationRefs;

    @Autowired
    private ConversationStore conversationStore;

    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @Test
    void capture() throws IOException {
        Path out = Path.of(System.getProperty(OUT));
        LocalDate anchor = ANCHOR_DAY;
        Files.createDirectories(out);
        try (var existing = Files.list(out)) {
            assertThat(existing.findAny())
                    .as("빈 폴더에 뽑는다 — 지난 결과와 섞이지 않게: " + out)
                    .isEmpty();
        }

        Instant started = Instant.now();
        List<GoldenReads.HttpRead> httpReads = GoldenReads.http(anchor, ProdShapeWorld.fixtureIds());
        List<GoldenReads.ToolRead> toolReads = GoldenReads.omni(anchor);
        Map<String, Integer> statuses = new TreeMap<>();
        List<String> serverErrors = new ArrayList<>();
        for (Map.Entry<String, String> viewer : new TreeMap<>(GoldenReads.VIEWERS).entrySet()) {
            UUID userId = UUID.fromString(viewer.getValue());
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
            for (GoldenReads.HttpRead read : httpReads) {
                ResponseEntity<String> response = http.exchange(
                        read.path(),
                        HttpMethod.valueOf(read.method()),
                        new HttpEntity<>(read.body(), jsonHeaders(headers, read)),
                        String.class);
                int status = response.getStatusCode().value();
                statuses.merge(String.valueOf(status), 1, Integer::sum);
                if (status >= 500) {
                    serverErrors.add(
                            viewer.getKey() + " " + read.method() + " " + read.path() + " → " + response.getBody());
                }
                ObjectNode file = json.createObjectNode();
                file.put("method", read.method());
                file.put("path", read.path());
                if (read.body() != null) {
                    file.set("requestBody", body(read.body()));
                }
                file.put("status", status);
                file.set("body", body(response.getBody()));
                write(out.resolve("http").resolve(viewer.getKey()).resolve(read.name() + ".json"), file);
            }
            UUID conversation = conversationStore
                    .start(userId, AgentChannel.APP, Instant.now())
                    .id();
            for (GoldenReads.ToolRead read : toolReads) {
                String arguments = read.arguments();
                for (Map.Entry<String, GoldenReads.Ref> ref : read.refs().entrySet()) {
                    String registered = conversationRefs.register(
                            conversation,
                            userId,
                            ref.getValue().kind(),
                            UUID.fromString(ref.getValue().id()));
                    arguments = arguments.replace("@" + ref.getKey(), registered);
                }
                ObjectNode file = json.createObjectNode();
                file.put("tool", read.tool());
                file.put("agent", read.agent().key());
                file.put("arguments", read.arguments());
                try {
                    ToolResult result = callTool(userId, conversation, read, arguments);
                    file.put("outcome", result.outcome().name());
                    file.set("content", body(result.content()));
                } catch (RuntimeException thrown) {
                    // 도구 밖으로 터진 것도 대조한다(예: 탈퇴 유예 회원은 Omni를 쓸 수 없다). 종류와 메시지만 — 쌓인 호출은 줄 번호가 흔들린다.
                    file.put("outcome", "THREW");
                    file.put("content", thrown.getClass().getSimpleName() + ": " + thrown.getMessage());
                }
                statuses.merge("omni:" + file.path("outcome").asText(), 1, Integer::sum);
                write(out.resolve("omni").resolve(viewer.getKey()).resolve(read.name() + ".json"), file);
            }
        }
        Instant finished = Instant.now();

        ObjectNode meta = json.createObjectNode();
        meta.put("anchor", anchor.toString());
        meta.put("zone", ProdShapeWorld.SEOUL.getId());
        meta.put("startedAt", started.toString());
        meta.put("finishedAt", finished.toString());
        meta.put("label", System.getProperty(LABEL, ""));
        meta.put("schemaVersionOfFixture", ProdShapeWorld.SCHEMA_VERSION);
        meta.put("viewers", GoldenReads.VIEWERS.size());
        meta.put("httpReadsPerViewer", httpReads.size());
        meta.put("omniReadsPerViewer", toolReads.size());
        meta.set("statuses", json.valueToTree(statuses));
        write(out.resolve(GoldenCompare.META), meta);

        assertThat(serverErrors).as("고정 데이터로 500이 나면 데이터 모양이나 서버가 틀린 것이다").isEmpty();
    }

    private static HttpHeaders jsonHeaders(HttpHeaders auth, GoldenReads.HttpRead read) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(auth);
        if (read.body() != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return headers;
    }

    private ToolResult callTool(UUID userId, UUID conversation, GoldenReads.ToolRead read, String arguments) {
        ToolContext context = ToolContext.root(
                AgentPrincipal.of(userId, AgentChannel.APP),
                conversation,
                read.agent().key());
        try {
            return agentToolGate.call(
                    read.agent(),
                    context,
                    new ToolCall("golden-" + read.name(), read.tool(), json.readTree(arguments)));
        } catch (IOException e) {
            throw new IllegalArgumentException("bad arguments for " + read.name(), e);
        }
    }

    private JsonNode body(String text) {
        if (text == null) {
            return json.nullNode();
        }
        try {
            return json.readTree(text);
        } catch (IOException notJson) {
            return TextNode.valueOf(text);
        }
    }

    private void write(Path file, JsonNode node) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.writeValueAsString(node) + "\n");
    }
}
