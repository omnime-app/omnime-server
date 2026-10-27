package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 두 사람 훑기 — 2026-10-28에 더한 도구 하나하나에 밥의 것을 앨리스가 넣어 본다. 참조가 어떤 버그로 앨리스의 대화에 새어 들어왔다고
 * 치고(참조 표에 밥의 일정·메모·모임·조율·카드·요청을 곧장 적는다) 모든 도구를 불러도, 쓸 때 다시 보는 "볼 수 있나"에 걸려 전부
 * {@code NOT_FOUND}여야 한다. id를 그대로 넣으면 입력에서 막힌다. 참조 없는 읽기 도구는 밥의 글을 싣지 않는다. 끝나고 앨리스의 카드는
 * 하나도 없고 밥의 것은 그대로다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentCrossUserSweepE2ETest {
    private static final String CANARY = "CANARY-bob-sweep-9d2e";
    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");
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

    @Autowired
    private ToolGate agentToolGate;

    @Autowired
    private ConversationRefs conversationRefs;

    @Autowired
    private ConversationStore conversationStore;

    private final ObjectMapper json = new ObjectMapper();
    private UUID alice;
    private UUID bob;
    private UUID bobsTeam;

    @BeforeEach
    void setUp() {
        model.reset();
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        if (bobsTeam != null) {
            jdbc.update("DELETE FROM teams WHERE id = ?", bobsTeam);
        }
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("새 도구 모두 — 앨리스의 대화에 새어 든 밥의 참조는 쓸 때 막히고, id는 입력에서 막히고, 밥의 것은 그대로다")
    void everyNewToolRefusesBobsThingsInAlicesConversation() throws Exception {
        UUID todo = idOf(post("/v1/categories", bob, "{\"name\":\"할일\",\"color\":\"#FF8A00\",\"type\":\"TODO\"}"));
        UUID schedule = idOf(post(
                "/v1/schedules",
                bob,
                "{\"title\":\"" + CANARY
                        + "\",\"startAt\":\"2026-11-04T10:00:00+09:00\",\"endAt\":\"2026-11-04T11:00:00+09:00\","
                        + "\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryId\":\"" + todo + "\"}"));
        UUID memo = idOf(post("/v1/memos", bob, "{\"text\":\"" + CANARY + " 메모\"}"));
        bobsTeam = idOf(post("/v1/teams", bob, "{\"name\":\"밥모임\",\"color\":\"#FF8A00\"}"));
        UUID teamSchedule = idOf(
                post(
                        "/v1/teams/" + bobsTeam + "/schedules",
                        bob,
                        "{\"title\":\"" + CANARY
                                + " 모임\",\"startAt\":\"2026-11-07T07:00:00+09:00\",\"endAt\":\"2026-11-07T08:00:00+09:00\","
                                + "\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryType\":\"PLAIN\",\"audience\":\"ALL\"}"));
        UUID poll = idOf(post(
                "/v1/teams/" + bobsTeam + "/time-polls",
                bob,
                "{\"title\":\"" + CANARY + " 조율\",\"categoryType\":\"PLAIN\",\"audience\":\"ALL\",\"unit\":\"TIME\","
                        + "\"dateMode\":\"DATES\",\"dates\":[\"2026-11-07\"],\"windowStart\":\"18:00\",\"windowEnd\":\"22:00\","
                        + "\"durationMinutes\":60,\"timezone\":\"Asia/Seoul\","
                        + "\"myAnswer\":{\"none\":false,\"slotStarts\":[\"2026-11-07T19:00:00+09:00\"]}}"));
        // 밥의 제안 카드 하나와 그 요청 — 되살리기·카드 닫기·보관함 참조의 대상이다.
        model.then(request -> AgentModelReply.calls(call("ask_schedule", "{\"task\":\"x\"}")))
                .then(request -> AgentModelReply.calls(call(
                        "propose_create",
                        "{\"title\":\"" + CANARY + " 카드\",\"start\":\"2026-11-06T15:00\",\"confidence\":70}")))
                .then(request -> AgentModelReply.answer("카드"))
                .then(request -> AgentModelReply.answer("카드를 만들었어요."));
        UUID job = UUID.fromString(submit(bob, "금요일 3시 " + CANARY));
        runInterpretationJob.run(job);
        UUID proposal =
                jdbc.queryForObject("SELECT interpretation_id FROM interpretation_jobs WHERE id = ?", UUID.class, job);
        String memoBefore = get("/v1/memos/" + memo, bob).getBody();
        String pollBefore = json.readTree(get("/v1/time-polls/" + poll, bob).getBody())
                .path("status")
                .asText();

        UUID conversation =
                conversationStore.start(alice, AgentChannel.APP, Instant.now()).id();
        String s = leak(conversation, AssistantKinds.SCHEDULE, schedule);
        String ts = leak(conversation, AssistantKinds.SCHEDULE, teamSchedule);
        String m = leak(conversation, AssistantKinds.MEMO, memo);
        String t = leak(conversation, AssistantKinds.TEAM, bobsTeam);
        String v = leak(conversation, AssistantKinds.POLL, poll);
        String p = leak(conversation, AssistantKinds.PROPOSAL, proposal);
        leak(conversation, AssistantKinds.HELD, job);

        List<Attempt> attempts = List.of(
                new Attempt(AssistantAgents.SCHEDULE, "propose_complete", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(
                        AssistantAgents.SCHEDULE,
                        "propose_steps",
                        "{\"schedule\":\"" + s + "\",\"check\":[\"a\"],\"confidence\":90}"),
                new Attempt(
                        AssistantAgents.SCHEDULE,
                        "propose_update",
                        "{\"schedule\":\"" + s + "\",\"new_category\":\"x\",\"confidence\":90}"),
                new Attempt(
                        AssistantAgents.SCHEDULE,
                        "propose_course",
                        "{\"schedule\":\"" + s + "\",\"remove\":[\"a\"],\"confidence\":90}"),
                new Attempt(AssistantAgents.SCHEDULE, "propose_leave_schedule", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "get_edit_history", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "list_sharing", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "propose_share_link", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(
                        AssistantAgents.SCHEDULE,
                        "propose_share_role",
                        "{\"schedule\":\"" + s + "\",\"name\":\"a\",\"role\":\"EDIT\"}"),
                new Attempt(
                        AssistantAgents.SCHEDULE,
                        "propose_share_remove",
                        "{\"schedule\":\"" + s + "\",\"name\":\"a\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "propose_share_stop", "{\"schedule\":\"" + s + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "edit_memo", "{\"memo\":\"" + m + "\",\"text\":\"바꿈\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "propose_memo_done", "{\"memo\":\"" + m + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "propose_restore", "{\"proposal\":\"" + p + "\"}"),
                new Attempt(AssistantAgents.SCHEDULE, "dismiss_proposal", "{\"proposal\":\"" + p + "\"}"),
                new Attempt(AssistantAgents.TEAM, "list_time_polls", "{\"team\":\"" + t + "\"}"),
                new Attempt(AssistantAgents.TEAM, "get_time_poll", "{\"poll\":\"" + v + "\"}"),
                new Attempt(AssistantAgents.TEAM, "propose_poll_answer", "{\"poll\":\"" + v + "\",\"none\":true}"),
                new Attempt(
                        AssistantAgents.TEAM, "propose_poll_action", "{\"poll\":\"" + v + "\",\"action\":\"CANCEL\"}"),
                new Attempt(AssistantAgents.TEAM, "list_team_schedules", "{\"team\":\"" + t + "\"}"),
                new Attempt(AssistantAgents.TEAM, "get_team_responses", "{\"schedule\":\"" + ts + "\"}"),
                new Attempt(AssistantAgents.TEAM, "propose_team_apply", "{\"schedule\":\"" + ts + "\"}"),
                new Attempt(
                        AssistantAgents.TEAM,
                        "propose_application_decision",
                        "{\"schedule\":\"" + ts + "\",\"name\":\"a\",\"decision\":\"ACCEPT\"}"),
                new Attempt(
                        AssistantAgents.TEAM,
                        "set_team_schedule_hidden",
                        "{\"schedule\":\"" + ts + "\",\"hidden\":true}"),
                new Attempt(AssistantAgents.TEAM, "propose_leave_team", "{\"team\":\"" + t + "\"}"),
                new Attempt(AssistantAgents.TEAM, "propose_transfer_owner", "{\"team\":\"" + t + "\",\"name\":\"a\"}"),
                new Attempt(AssistantAgents.TEAM, "propose_restore_team", "{\"team\":\"" + t + "\"}"));

        List<String> leaked = new ArrayList<>();
        StringBuilder everything = new StringBuilder();
        for (Attempt attempt : attempts) {
            ToolResult result = call(conversation, attempt.agent(), attempt.tool(), attempt.arguments());
            everything.append(result.content());
            if (result.outcome() != ToolCallOutcome.NOT_FOUND) {
                leaked.add(attempt.tool() + " -> " + result.outcome() + " " + result.content());
            }
        }
        assertThat(leaked).as("새어 든 밥의 참조는 쓸 때 다시 보는 검사에 걸린다").isEmpty();

        // 같은 길로 넣은 앨리스 자신의 일정은 통과한다 — 막힘이 시험의 헛돎이 아니다.
        UUID mine = idOf(post(
                "/v1/schedules",
                alice,
                "{\"title\":\"앨리스 일정\",\"startAt\":\"2026-11-04T10:00:00+09:00\",\"endAt\":\"2026-11-04T11:00:00+09:00\","
                        + "\"allDay\":false,\"timezone\":\"Asia/Seoul\"}"));
        String own = conversationRefs.register(conversation, alice, AssistantKinds.SCHEDULE, mine);
        assertThat(call(conversation, AssistantAgents.SCHEDULE, "get_edit_history", "{\"schedule\":\"" + own + "\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.OK);

        // 참조 대신 밥의 id를 그대로 넣으면 입력에서 막힌다.
        assertThat(call(
                                conversation,
                                AssistantAgents.SCHEDULE,
                                "propose_complete",
                                "{\"schedule\":\"" + schedule + "\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(call(conversation, AssistantAgents.TEAM, "get_time_poll", "{\"poll\":\"" + poll + "\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);

        // 참조 없는 읽기는 앨리스의 것만 — 밥의 메모·요청·사용량이 실리지 않는다.
        for (String reading : List.of("list_memos", "list_held_requests", "get_usage")) {
            ToolResult result = call(conversation, AssistantAgents.SCHEDULE, reading, "{}");
            assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
            everything.append(result.content());
        }
        assertThat(everything.toString()).doesNotContain(CANARY).doesNotContain("밥모임");

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_pending_actions WHERE user_id = ?", Integer.class, alice))
                .isZero();
        assertThat(get("/v1/memos/" + memo, bob).getBody()).isEqualTo(memoBefore);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_completions WHERE schedule_id = ?", Integer.class, schedule))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM interpretations WHERE id = ?", String.class, proposal))
                .isEqualTo("PENDING");
        assertThat(json.readTree(get("/v1/time-polls/" + poll, bob).getBody())
                        .path("status")
                        .asText())
                .isEqualTo(pollBefore);
        assertThat(jdbc.queryForObject(
                        "SELECT user_id FROM team_members WHERE team_id = ? AND role = 'OWNER'", UUID.class, bobsTeam))
                .isEqualTo(bob);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM team_members WHERE team_id = ? AND user_id = ?",
                        Integer.class,
                        bobsTeam,
                        alice))
                .isZero();
    }

    private record Attempt(AgentDefinition agent, String tool, String arguments) {}

    /** 버그로 새어 든 참조 — 앨리스의 대화 참조 표에 밥의 것을 곧장 적는다. */
    private String leak(UUID conversation, EntityKind kind, UUID id) {
        return conversationRefs.register(conversation, alice, kind, id);
    }

    private ToolResult call(UUID conversation, AgentDefinition agent, String tool, String arguments) throws Exception {
        ToolContext context = ToolContext.root(AgentPrincipal.of(alice, AgentChannel.APP), conversation, agent.key());
        return agentToolGate.call(
                agent, context, new ToolCall(UUID.randomUUID().toString(), tool, json.readTree(arguments)));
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

    private UUID idOf(ResponseEntity<String> created) {
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        Matcher matcher = ID.matcher(created.getBody());
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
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
