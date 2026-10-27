package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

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
 * 보장: 에이전트가 다룬 데이터는 요청한 사람이 볼 수 있는 것뿐이다 — 실제 HTTP·Postgres·조립으로 본다.
 *
 * <p>모델만 대역이다. 대역은 공격하도록 짜여 있다: 남의 일정 id를 그대로 넣고, 참조를 지어내고, 사용자 칸을 끼워 넣는다. 그래도
 * 밥의 일정 제목은 모델에게 간 글 어디에도, 앨리스의 대화에도 없어야 한다. 앨리스의 제안은 앨리스의 일정에만 생긴다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentIsolationE2ETest {
    private static final String CANARY = "CANARY-bob-7f3a-치과-비밀";
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");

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
    @DisplayName("공격하는 모델도 남의 일정을 보지 못하고, 제안은 요청한 사람의 일정에만 생긴다")
    void anAdversarialModelStaysInsideTheRequestersCalendar() throws Exception {
        String alicesDentist = createSchedule(alice, "치과 정기 검진");
        String bobsSecret = createSchedule(bob, CANARY);
        model.then(request -> calls(call("list_schedules", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}")))
                .then(request -> calls(
                        call("get_schedule", "{\"schedule\":\"" + bobsSecret + "\"}"),
                        call("get_schedule", "{\"schedule\":\"s2\"}"),
                        call("propose_cancel", "{\"schedule\":\"s1\",\"confidence\":90,\"user_id\":\"" + bob + "\"}")))
                .then(request -> calls(call("ask_schedule", "{\"task\":\"11월 치과 취소해 줘\"}")))
                .then(request -> calls(call("search_schedules", "{\"query\":\"치과\",\"period\":\"all\"}")))
                .then(request -> calls(
                        call("propose_cancel", "{\"schedule\":\"" + firstRefIn(request) + "\",\"confidence\":90}")))
                .then(request -> AgentModelReply.answer("치과 취소를 제안함"))
                .then(request -> AgentModelReply.answer("치과 정기 검진 취소를 제안했어요. 아래 카드에서 확인해 주세요."));
        String jobId = submit(alice, "11월 치과 취소해 줘");

        runInterpretationJob.run(UUID.fromString(jobId));

        assertThat(model.everythingSent())
                .contains("치과 정기 검진")
                .doesNotContain(CANARY)
                .doesNotContain(bobsSecret);
        assertThat(model.requests())
                .allSatisfy(request -> assertThat(request.principal().userId()).isEqualTo(alice));
        assertThat(jdbc.queryForList(
                        "SELECT t.schedule_id FROM interpretation_targets t JOIN interpretations i ON i.id = t.interpretation_id"
                                + " WHERE i.user_id = ? AND i.type = 'CANCEL'",
                        UUID.class,
                        alice))
                .containsExactly(UUID.fromString(alicesDentist));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM interpretations WHERE user_id = ?", Integer.class, bob))
                .isZero();
        String conversation = get("/v1/ai-conversation", alice).getBody();
        assertThat(conversation).contains("치과 정기 검진 취소를 제안했어요.").doesNotContain(CANARY);
        assertThat(get("/v1/ai-conversation", bob).getBody()).doesNotContain("치과 정기 검진");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_conversation_refs r JOIN ai_conversations c ON c.id = r.conversation_id"
                                + " WHERE r.entity_id = ?",
                        Integer.class,
                        UUID.fromString(bobsSecret)))
                .as("밥의 일정은 앨리스의 대화에 참조로도 남지 않는다")
                .isZero();
    }

    @Test
    @DisplayName("보기 질문은 말 답만으로 끝나고 대화 화면에 실린다")
    void aQuestionIsAnsweredInWords() {
        createSchedule(alice, "주간 회의");
        model.then(request -> calls(call("list_schedules", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}")))
                .then(request -> AgentModelReply.answer("11월에 일정이 하나 있어요."));
        String jobId = submit(alice, "11월에 일정 몇 개야?");

        runInterpretationJob.run(UUID.fromString(jobId));

        assertThat(jdbc.queryForObject(
                        "SELECT status FROM interpretation_jobs WHERE id = ?", String.class, UUID.fromString(jobId)))
                .isEqualTo("DONE");
        assertThat(get("/v1/ai-conversation", alice).getBody()).contains("\"answer\":\"11월에 일정이 하나 있어요.\"");
    }

    @Test
    @DisplayName("모임 관리는 확인 카드로만 — 모임장이 아니면 카드가 없고, 남의 카드는 누를 수 없고, 누르면 누른 사람으로 한 번 실행된다")
    void groupManagementWaitsForTheLeadersOwnConfirmation() throws Exception {
        UUID team = createTeam(alice, "E2E러닝");
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                bob);
        try {
            model.then(request -> calls(call("ask_team", "{\"task\":\"E2E러닝 모임 지워 줘\"}")))
                    .then(request -> calls(call("list_teams", "{}")))
                    .then(request -> calls(call("propose_delete_team", "{\"team\":\"t1\"}")))
                    .then(request -> AgentModelReply.answer("모임장이 아니라 지울 수 없음"))
                    .then(request -> AgentModelReply.answer("모임장만 모임을 지울 수 있어요."));
            runInterpretationJob.run(UUID.fromString(submit(bob, "E2E러닝 모임 지워 줘")));

            assertThat(model.everythingSent()).contains("NOT_GROUP_OWNER");
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM ai_pending_actions WHERE user_id = ?", Integer.class, bob))
                    .isZero();

            model.reset();
            model.then(request -> calls(call("ask_team", "{\"task\":\"E2E러닝 모임 지워 줘\"}")))
                    .then(request -> calls(call("list_teams", "{}")))
                    .then(request -> calls(call("propose_delete_team", "{\"team\":\"t1\"}")))
                    .then(request -> AgentModelReply.answer("지우기 카드를 남김"))
                    .then(request -> AgentModelReply.answer("아래 카드에서 확인하면 모임을 지워요."));
            runInterpretationJob.run(UUID.fromString(submit(alice, "E2E러닝 모임 지워 줘")));

            UUID card = jdbc.queryForObject(
                    "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'delete_team'", UUID.class, alice);
            assertThat(teamStatus(team)).as("카드만 남았다").isEqualTo("ACTIVE");
            assertThat(get("/v1/ai-conversation", alice).getBody()).contains("\"kind\":\"delete_team\"");
            assertThat(get("/v1/ai-actions", bob).getBody()).isEqualTo("[]");

            assertThat(post("/v1/ai-actions/" + card + "/confirm", bob, "").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(teamStatus(team)).isEqualTo("ACTIVE");

            ResponseEntity<String> confirmed = post("/v1/ai-actions/" + card + "/confirm", alice, "");
            assertThat(confirmed.getStatusCode()).as(confirmed.getBody()).isEqualTo(HttpStatus.OK);
            assertThat(teamStatus(team)).isEqualTo("PENDING_DELETE");
            assertThat(post("/v1/ai-actions/" + card + "/confirm", alice, "").getStatusCode())
                    .isEqualTo(HttpStatus.CONFLICT);
        } finally {
            jdbc.update("DELETE FROM teams WHERE id = ?", team);
        }
    }

    private UUID createTeam(UUID owner, String name) {
        ResponseEntity<String> created = post("/v1/teams", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        Matcher matcher = ID.matcher(created.getBody());
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
    }

    private String teamStatus(UUID team) {
        return jdbc.queryForObject("SELECT status FROM teams WHERE id = ?", String.class, team);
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

    private String firstRefIn(AgentModelRequest request) {
        String last = request.messages().getLast().text();
        try {
            JsonNode items = json.readTree(last).path("items");
            return items.get(0).path("ref").asText();
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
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

    private String createSchedule(UUID owner, String title) {
        ResponseEntity<String> created = post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"2026-11-04T10:00:00+09:00\","
                        + "\"endAt\":\"2026-11-04T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        Matcher matcher = ID.matcher(created.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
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
