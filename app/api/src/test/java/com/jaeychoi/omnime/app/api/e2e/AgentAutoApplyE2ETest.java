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
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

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
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?", team));
        TeamCleanup.delete(jdbc, "id IN (SELECT team_id FROM team_members WHERE user_id IN (?, ?))", alice, bob);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("자동 모드면 나만 있는 새 모임을 바로 만들고, 그 사람만 한 번 되돌린다")
    void createsAGroupRightAwayAndOnlyItsOwnerUndoesItOnce() throws Exception {
        automatic(alice);
        teamTurn(alice, "러닝 모임 만들어 줘", call("propose_create_team", "{\"name\":\"E2E바로러닝\",\"confidence\":95}"));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("kind").asText()).isEqualTo("create_team");
        assertThat(card.path("status").asText()).isEqualTo("DONE");
        assertThat(card.path("autoApplied").asBoolean()).isTrue();
        assertThat(card.path("undoable").asBoolean()).isTrue();
        assertThat(card.path("undoableUntil").isTextual()).isTrue();
        assertThat(card.path("summary").asText()).isEqualTo("‘E2E바로러닝’ 모임을 만들었어요");
        UUID team = UUID.fromString(card.path("result").path("teamId").asText());
        teams.add(team);
        assertThat(teamStatus(team)).isEqualTo("ACTIVE");
        assertThat(get("/v1/ai-actions", alice).getBody()).as("기다리는 카드가 아니다").isEqualTo("[]");
        String undo = "/v1/ai-actions/" + card.path("id").asText() + "/undo";

        assertThat(post(undo, bob, "").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(teamStatus(team)).isEqualTo("ACTIVE");

        ResponseEntity<String> undone = post(undo, alice, "");
        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode after = json.readTree(undone.getBody());
        assertThat(after.path("undoable").asBoolean()).isFalse();
        assertThat(after.path("undoneAt").isTextual()).isTrue();
        assertThat(teamStatus(team)).isEqualTo("PENDING_DELETE");

        ResponseEntity<String> again = post(undo, alice, "");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody()).contains("ALREADY_REVERTED");
    }

    @Test
    @DisplayName("바로 만든 모임에 그사이 누가 들었으면 되돌리지 않는다 — 멤버는 지우는 잠금 안에서 본다")
    void doesNotUndoAGroupSomeoneJoinedSince() throws Exception {
        automatic(alice);
        teamTurn(alice, "러닝 모임 만들어 줘", call("propose_create_team", "{\"name\":\"E2E든러닝\",\"confidence\":95}"));
        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        UUID team = UUID.fromString(card.path("result").path("teamId").asText());
        teams.add(team);
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                bob);

        ResponseEntity<String> undo = post("/v1/ai-actions/" + card.path("id").asText() + "/undo", alice, "");

        assertThat(undo.getStatusCode()).as(undo.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(undo.getBody()).contains("NOT_UNDOABLE");
        assertThat(teamStatus(team)).isEqualTo("ACTIVE");
        JsonNode after = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(after.path("undoneAt").isMissingNode()
                        || after.path("undoneAt").isNull())
                .as("되돌린 것으로 남지 않는다")
                .isTrue();
    }

    @Test
    @DisplayName("확인 모드면 카드로 남고, 눌러 실행한 카드는 되돌리기가 없다")
    void manualModeLeavesACardAndAConfirmedCardIsNotUndoable() throws Exception {
        teamTurn(alice, "러닝 모임 만들어 줘", call("propose_create_team", "{\"name\":\"E2E확인러닝\",\"confidence\":100}"));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("status").asText()).isEqualTo("PENDING");
        assertThat(card.path("autoApplied").asBoolean()).isFalse();
        assertThat(card.path("undoable").asBoolean()).isFalse();
        String id = card.path("id").asText();
        ResponseEntity<String> confirmed = post("/v1/ai-actions/" + id + "/confirm", alice, "");
        assertThat(confirmed.getStatusCode()).as(confirmed.getBody()).isEqualTo(HttpStatus.OK);
        teams.add(UUID.fromString(
                json.readTree(confirmed.getBody()).path("result").path("teamId").asText()));

        ResponseEntity<String> undo = post("/v1/ai-actions/" + id + "/undo", alice, "");
        assertThat(undo.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(undo.getBody()).contains("NOT_UNDOABLE");
    }

    @Test
    @DisplayName("확신을 내지 않으면 자동 모드여도 카드다")
    void noConfidenceLeavesACard() throws Exception {
        automatic(alice);
        teamTurn(alice, "러닝 모임 만들어 줘", call("propose_create_team", "{\"name\":\"E2E모름러닝\"}"));

        assertThat(onlyCardIn(get("/v1/ai-conversation", alice).getBody())
                        .path("status")
                        .asText())
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("메모 끝냄은 자동 모드에 확신 100이어도 언제나 카드다 — 메모는 되살릴 길이 없다")
    void aFinishedMemoIsAlwaysACard() throws Exception {
        automatic(alice);
        writeMemo(alice, "원단 구매");
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"원단 메모 지워 줘\"}")))
                .then(request -> calls(call("list_memos", "{}")))
                .then(request -> calls(call(
                        "propose_memo_done", "{\"memo\":\"" + memoRefIn(request, "원단 구매") + "\",\"confidence\":100}")))
                .then(request -> AgentModelReply.answer("메모 카드"))
                .then(request -> AgentModelReply.answer("‘원단 구매’ 메모를 지울까요?"));
        runInterpretationJob.run(UUID.fromString(submit(alice, "원단 메모 지워 줘")));

        JsonNode card = onlyCardIn(get("/v1/ai-conversation", alice).getBody());
        assertThat(card.path("kind").asText()).isEqualTo("finish_memo");
        assertThat(card.path("status").asText()).isEqualTo("PENDING");
        assertThat(card.path("autoApplied").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM memos WHERE user_id = ?", Integer.class, alice))
                .as("누르기 전에는 지우지 않는다")
                .isOne();

        ResponseEntity<String> confirmed =
                post("/v1/ai-actions/" + card.path("id").asText() + "/confirm", alice, "");

        assertThat(confirmed.getStatusCode()).as(confirmed.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM memos WHERE user_id = ?", Integer.class, alice))
                .isZero();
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

    /** 안내 → 모임 에이전트(모임 목록 → 주어진 호출) → 말 답. */
    private void teamTurn(UUID user, String said, ToolCall... proposing) {
        model.then(request -> calls(call("ask_team", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(proposing))
                .then(request -> AgentModelReply.answer("결과"))
                .then(request -> AgentModelReply.answer("결과를 알려 드려요."));
        runInterpretationJob.run(UUID.fromString(submit(user, said)));
    }

    private JsonNode onlyCardIn(String conversation) throws Exception {
        JsonNode actions = json.readTree(conversation).path("content").get(0).path("actions");
        assertThat(actions.size()).as(conversation).isEqualTo(1);
        return actions.get(0);
    }

    private String teamStatus(UUID team) {
        return jdbc.queryForObject("SELECT status FROM teams WHERE id = ?", String.class, team);
    }

    private void writeMemo(UUID owner, String text) {
        ResponseEntity<String> written = post("/v1/memos", owner, "{\"text\":\"" + text + "\"}");
        assertThat(written.getStatusCode().is2xxSuccessful())
                .as(written.getBody())
                .isTrue();
    }

    /** 메모 목록 결과에서 그 글의 참조. */
    private String memoRefIn(AgentModelRequest request, String text) {
        try {
            for (JsonNode item :
                    json.readTree(request.messages().getLast().text()).path("items")) {
                if (text.equals(item.path("text").asText())) {
                    return item.path("ref").asText();
                }
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
        throw new IllegalStateException("memo not listed: " + text);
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
