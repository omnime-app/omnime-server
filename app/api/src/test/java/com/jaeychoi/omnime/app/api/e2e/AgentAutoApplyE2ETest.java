package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 보장: 자동 모드에서 확신이 하한을 넘으면 Omni가 카드를 기다리지 않고 바로 하고, 그 카드는 대화에 "했어요"로 남는다. 되돌리기는 바로 한
 * 일 중 되돌리는 길이 있는 것만, 그 사람만, 한 번만이다(2026-10-29). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentAutoApplyE2ETest {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");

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
    private ReplayingAgentModel model;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> teams = new ArrayList<>();
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        model.reset();
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("자동 모드면 할 일 완료를 바로 하고, 그 사람만 한 번 되돌린다")
    void completesRightAwayAndOnlyItsOwnerUndoesItOnce() throws Exception {
        automatic(alice);
        String report = todo(alice, "E2E 바로 보고서");
        scheduleTurn(alice, "보고서 다 했어", call("propose_complete", COMPLETE.formatted(95)));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("kind").asText()).isEqualTo("complete");
        assertThat(card.path("status").asText()).isEqualTo("DONE");
        assertThat(card.path("autoApplied").asBoolean()).isTrue();
        assertThat(card.path("undoable").asBoolean()).isTrue();
        assertThat(card.path("undoableUntil").isTextual()).isTrue();
        assertThat(checks(report)).isOne();
        assertThat(get("/v1/ai-actions", alice).getBody()).as("기다리는 카드가 아니다").isEqualTo("[]");
        String undo = "/v1/ai-actions/" + card.path("id").asText() + "/undo";

        assertThat(post(undo, bob, "").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(checks(report)).isOne();

        ResponseEntity<String> undone = post(undo, alice, "");
        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode after = json.readTree(undone.getBody());
        assertThat(after.path("undoable").asBoolean()).isFalse();
        assertThat(after.path("undoneAt").isTextual()).isTrue();
        assertThat(checks(report)).isZero();

        ResponseEntity<String> again = post(undo, alice, "");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody()).contains("ALREADY_REVERTED");
    }

    @Test
    @DisplayName("확인 모드면 카드로 남고, 눌러 실행한 카드는 되돌리기가 없다")
    void manualModeLeavesACardAndAConfirmedCardIsNotUndoable() throws Exception {
        String report = todo(alice, "E2E 확인 보고서");
        scheduleTurn(alice, "보고서 다 했어", call("propose_complete", COMPLETE.formatted(100)));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("status").asText()).isEqualTo("PENDING");
        assertThat(card.path("autoApplied").asBoolean()).isFalse();
        assertThat(checks(report)).isZero();

        ResponseEntity<String> confirmed =
                post("/v1/ai-actions/" + card.path("id").asText() + "/confirm", alice, "");
        assertThat(confirmed.getStatusCode()).as(confirmed.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(confirmed.getBody()).path("undoable").asBoolean())
                .isFalse();
        assertThat(checks(report)).isOne();
        assertThat(post("/v1/ai-actions/" + card.path("id").asText() + "/undo", alice, "")
                        .getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("확신을 내지 않으면 자동 모드여도 카드다")
    void noConfidenceLeavesACard() throws Exception {
        automatic(alice);
        todo(alice, "E2E 모름 보고서");
        scheduleTurn(alice, "보고서 다 했어", call("propose_complete", "{\"schedule\":\"s1\",\"date\":\"2026-11-04\"}"));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("status").asText()).isEqualTo("PENDING");
        assertThat(card.path("autoApplied").asBoolean()).isFalse();
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    private void automatic(UUID user) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> patched = http.exchange(
                "/v1/me/automation-settings",
                HttpMethod.PATCH,
                new HttpEntity<>("{\"defaultMode\":\"AUTOMATIC\",\"minimumConfidence\":0.85}", headers),
                String.class);
        assertThat(patched.getStatusCode().is2xxSuccessful())
                .as(patched.getBody())
                .isTrue();
    }

    private static final String COMPLETE = "{\"schedule\":\"s1\",\"date\":\"2026-11-04\",\"confidence\":%d}";

    /** 안내 → 일정 에이전트(그날 목록 → 주어진 호출) → 말 답. */
    private void scheduleTurn(UUID user, String said, ToolCall... proposing) {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_schedules", "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}")))
                .then(request -> calls(proposing))
                .then(request -> AgentModelReply.answer("결과"))
                .then(request -> AgentModelReply.answer("결과를 알려 드려요."));
        runInterpretationJob.run(UUID.fromString(submit(user, said)));
    }

    /** 할 일 종류의 일정 하나(2026-11-04 10시). */
    private String todo(UUID owner, String title) throws Exception {
        ResponseEntity<String> category =
                post("/v1/categories", owner, "{\"name\":\"할일\",\"color\":\"#FF8A00\",\"type\":\"TODO\"}");
        assertThat(category.getStatusCode().is2xxSuccessful())
                .as(category.getBody())
                .isTrue();
        String categoryId = json.readTree(category.getBody()).path("id").asText();
        ResponseEntity<String> created = post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"2026-11-04T10:00:00+09:00\","
                        + "\"endAt\":\"2026-11-04T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\","
                        + "\"categoryId\":\"" + categoryId + "\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return json.readTree(created.getBody()).path("id").asText();
    }

    private int checks(String schedule) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM schedule_checks WHERE schedule_id = ?::uuid", Integer.class, schedule);
    }

    private JsonNode onlyCardIn(String conversation) throws Exception {
        JsonNode actions = json.readTree(conversation).path("content").get(0).path("actions");
        assertThat(actions.size()).as(conversation).isEqualTo(1);
        return actions.get(0);
    }

    private AgentModelReply calls(ToolCall... calls) {
        return AgentModelReply.calls(calls);
    }

    private ToolCall call(String name, String arguments) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, json.readTree(arguments));
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    private String submit(UUID user, String text) {
        ResponseEntity<String> sent = post("/v1/schedule-interpretations", user, "{\"text\":\"" + text + "\"}");
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private ResponseEntity<String> get(String path, UUID user) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(user)), String.class);
    }

    private ResponseEntity<String> post(String path, UUID user, String body) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders bearer(UUID user) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(user).value());
        return headers;
    }
}
