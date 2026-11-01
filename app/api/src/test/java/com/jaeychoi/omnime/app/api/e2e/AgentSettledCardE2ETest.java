package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 보장: 이미 넣은 카드를 다시 가리켜도 사람이 말한 일정에 닿는다 — 카드를 고치거나 닫으려 하면 서버가 까닭 코드와 그 카드가 만든 일정을 참조로
 * 돌려주고, 일정 칸에 카드 참조를 대면 그 일정으로 읽는다. 지운 일정은 없는 것이다(2026-10-28 실기기: "다음주 러닝 내일로 옮겨줘"·"지워줘"에
 * "카드가 이미 처리됐거나…"). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentSettledCardE2ETest {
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
    /** 도구 결과(모델에게 간 마지막 줄). 지시문에도 코드 이름이 있어 보낸 것 전부로는 가를 수 없다. */
    private final List<JsonNode> toolResults = new ArrayList<>();

    private UUID alice;

    @BeforeEach
    void setUp() {
        model.reset();
        toolResults.clear();
        alice = newUser();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM users WHERE id = ?", alice);
    }

    @Test
    @DisplayName("넣은 카드를 옮겨 달라면 고치기 도구가 까닭과 만든 일정을 돌려주고, 그 일정으로 바꾸기 카드가 나온다")
    void movingAnAddedCardChangesTheScheduleItMade() {
        UUID running = addedRunning();

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 러닝 내일로 옮겨줘\"}")))
                .then(request -> calls(call(
                        "propose_revision", "{\"proposal\":\"p1\",\"new_date\":\"2026-11-03\",\"confidence\":90}")))
                .then(request -> calls(call(
                        "propose_update",
                        "{\"schedule\":\""
                                + lastToolResult(request)
                                        .path("items")
                                        .get(0)
                                        .path("ref")
                                        .asText() + "\",\"new_date\":\"2026-11-03\",\"confidence\":90}")))
                .then(request -> remembered(request, AgentModelReply.answer("옮기기 카드")))
                .then(request -> AgentModelReply.answer("러닝을 내일로 옮기는 카드를 만들었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "다음주 러닝 내일로 옮겨줘")));

        JsonNode revised = toolResults.getFirst();
        assertThat(revised.path("not_proposed").asText()).isEqualTo("ALREADY_ADDED_CHANGE_THE_SCHEDULE");
        assertThat(revised.path("items").get(0).path("kind").asText()).isEqualTo("schedule");
        assertThat(revised.path("items").get(0).path("title").asText()).isEqualTo("러닝");
        assertThat(pendingTargeting("UPDATE", running))
                .as(toolResults.toString())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("넣은 카드를 지워 달라면 닫기 도구가 까닭과 만든 일정을 돌려주고, 그 일정으로 취소 카드가 나온다")
    void deletingAnAddedCardCancelsTheScheduleItMade() {
        UUID running = addedRunning();

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 러닝 지워줘\"}")))
                .then(request -> calls(call("dismiss_card", "{\"proposal\":\"p1\"}")))
                .then(request -> calls(call(
                        "propose_cancel",
                        "{\"schedule\":\""
                                + lastToolResult(request)
                                        .path("items")
                                        .get(0)
                                        .path("ref")
                                        .asText() + "\",\"confidence\":90}")))
                .then(request -> AgentModelReply.answer("취소 카드"))
                .then(request -> AgentModelReply.answer("러닝을 지우는 카드를 만들었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "러닝 지워줘")));

        JsonNode dismissed = toolResults.getFirst();
        assertThat(dismissed.path("not_dismissed").asText()).isEqualTo("ALREADY_ADDED_CHANGE_THE_SCHEDULE");
        assertThat(dismissed.path("items").get(0).path("title").asText()).isEqualTo("러닝");
        assertThat(pendingTargeting("CANCEL", running)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM interpretations WHERE user_id = ? AND type = 'CREATE'",
                        String.class,
                        alice))
                .isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("고쳐서 넣은 카드도 그 카드가 만든 일정이다 — 일정 칸에 카드 참조를 대면 그 일정의 취소 카드가 나온다")
    void aCardRefInAScheduleFieldMeansTheScheduleItMadeEvenWhenAddedWithEdits() {
        createRunningCard();
        UUID card = cardId();
        ResponseEntity<String> accepted = post(
                "/v1/schedule-proposals/" + card + "/accept-edited",
                alice,
                "{\"title\":\"저녁 러닝\",\"startAt\":\"2026-11-02T20:00:00+09:00\","
                        + "\"endAt\":\"2026-11-02T21:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\"}");
        assertThat(accepted.getStatusCode().is2xxSuccessful())
                .as(accepted.getBody())
                .isTrue();
        UUID running = scheduleMadeBy(card);

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 지워줘\"}")))
                .then(request -> calls(call("propose_cancel", "{\"schedule\":\"p1\",\"confidence\":90}")))
                .then(request -> AgentModelReply.answer("취소 카드"))
                .then(request -> AgentModelReply.answer("저녁 러닝을 지우는 카드를 만들었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "그거 지워줘")));

        assertThat(pendingTargeting("CANCEL", running)).isEqualTo(1);
    }

    @Test
    @DisplayName("넣은 일정을 그 뒤 지웠으면 카드는 지운 일정을 가리키지 않는다 — 까닭은 이미 지운 일정이다")
    void anAddedScheduleDeletedLaterIsGone() {
        UUID running = addedRunning();
        ResponseEntity<String> deleted = http.exchange(
                "/v1/schedules/" + running, HttpMethod.DELETE, new HttpEntity<>(bearer(alice)), String.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 내일로\"}")))
                .then(request -> calls(call(
                        "propose_revision", "{\"proposal\":\"p1\",\"new_date\":\"2026-11-03\",\"confidence\":90}")))
                .then(request ->
                        remembered(request, calls(call("propose_cancel", "{\"schedule\":\"p1\",\"confidence\":90}"))))
                .then(request -> remembered(request, AgentModelReply.answer("없음")))
                .then(request -> AgentModelReply.answer("러닝은 이미 지운 일정이에요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "러닝 내일로 옮겨줘")));

        assertThat(toolResults.getFirst().path("not_proposed").asText()).isEqualTo("SCHEDULE_ALREADY_DELETED");
        assertThat(toolResults.getFirst().path("items")).isEmpty();
        assertThat(toolResults.get(1).path("error").asText()).isEqualTo("NOT_FOUND");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM interpretations WHERE user_id = ? AND type <> 'CREATE'",
                        Integer.class,
                        alice))
                .isZero();
    }

    @Test
    @DisplayName("무시한 카드를 고치려 하면 넣은 적 없다는 까닭이다")
    void aDismissedCardSaysItWasNeverAdded() {
        createRunningCard();
        assertThat(post("/v1/schedule-proposals/" + cardId() + "/reject", alice, "{}")
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 내일로\"}")))
                .then(request -> calls(call(
                        "propose_revision", "{\"proposal\":\"p1\",\"new_date\":\"2026-11-03\",\"confidence\":90}")))
                .then(request -> remembered(request, AgentModelReply.answer("안 넣음")))
                .then(request -> AgentModelReply.answer("러닝은 넣지 않은 일정이에요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "러닝 내일로 옮겨줘")));

        assertThat(toolResults.getFirst().path("not_proposed").asText()).isEqualTo("CARD_DISMISSED");
    }

    @Test
    @DisplayName("고쳐 말해 갈음된 카드를 다시 가리키면 가장 새 카드를 돌려준다")
    void aRevisedCardPointsAtTheNewestCard() {
        createRunningCard();

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 8시로\"}")))
                .then(request -> calls(
                        call("propose_revision", "{\"proposal\":\"p1\",\"new_time\":\"20:00\",\"confidence\":90}")))
                .then(request -> calls(
                        call("propose_revision", "{\"proposal\":\"p1\",\"new_time\":\"21:00\",\"confidence\":90}")))
                .then(request -> remembered(request, AgentModelReply.answer("고친 카드")))
                .then(request -> AgentModelReply.answer("8시로 고친 카드를 만들었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "아니 8시로")));

        JsonNode again = toolResults.getFirst();
        assertThat(again.path("not_proposed").asText()).isEqualTo("CARD_REVISED_USE_THE_NEWER");
        assertThat(again.path("items").get(0).path("kind").asText()).isEqualTo("proposal");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM interpretations WHERE user_id = ? AND status = 'PENDING'",
                        Integer.class,
                        alice))
                .isEqualTo(1);
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** "다음주 비는 시간에 러닝 일정 잡아줘" → 새 일정 카드 → 수락. 만든 일정 id. */
    private UUID addedRunning() {
        createRunningCard();
        UUID card = cardId();
        ResponseEntity<String> accepted = post("/v1/schedule-proposals/" + card + "/accept", alice, "{}");
        assertThat(accepted.getStatusCode().is2xxSuccessful())
                .as(accepted.getBody())
                .isTrue();
        return scheduleMadeBy(card);
    }

    private void createRunningCard() {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"다음주 비는 시간에 러닝\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"러닝\",\"start\":\"2026-11-02T19:00\",\"confidence\":90}]}")))
                .then(request -> AgentModelReply.answer("러닝 카드"))
                .then(request -> AgentModelReply.answer("러닝을 아래 카드에서 확인해 주세요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "그럼 다음주 비는 시간에 러닝 일정 잡아줘")));
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM interpretations WHERE user_id = ? AND type = 'CREATE'",
                        String.class,
                        alice))
                .isEqualTo("PENDING");
    }

    private UUID cardId() {
        return jdbc.queryForObject(
                "SELECT id FROM interpretations WHERE user_id = ? AND type = 'CREATE'", UUID.class, alice);
    }

    private UUID scheduleMadeBy(UUID card) {
        return jdbc.queryForObject(
                "SELECT s.id FROM schedules s JOIN schedule_origins o ON o.schedule_id = s.id"
                        + " WHERE s.user_id = ? AND o.interpretation_id = ?",
                UUID.class,
                alice,
                card);
    }

    private int pendingTargeting(String type, UUID schedule) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT i.id FROM interpretations i JOIN interpretation_targets t ON t.interpretation_id = i.id"
                        + " WHERE i.user_id = ? AND i.type = ? AND i.status = 'PENDING' AND t.schedule_id = ?",
                alice,
                type,
                schedule);
        return rows.size();
    }

    /** 이 요청의 마지막 줄(바로 앞 도구 결과)을 남기고 답을 그대로 낸다. */
    private AgentModelReply remembered(AgentModelRequest request, AgentModelReply reply) {
        lastToolResult(request);
        return reply;
    }

    private JsonNode lastToolResult(AgentModelRequest request) {
        try {
            JsonNode result = json.readTree(request.messages().getLast().text());
            toolResults.add(result);
            return result;
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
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
