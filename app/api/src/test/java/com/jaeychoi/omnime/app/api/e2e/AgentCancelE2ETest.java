package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: Omni의 일정 지우기. 자동 모드에서 바로 지운 내 일정의 제안은 지운 일정을 대상으로 들고 수락됨으로 남는다(앱이 "지웠어요"와 되돌리기를
 * 그린다). 모임 일정은 모임 에이전트가 같은 취소 도구로 카드를 만들고 — 자동 모드여도 언제나 묻는다 — 만든 사람만 지울 수 있으며, 확인하면
 * 앱의 삭제와 같이 참여자에게 "삭제됐어요"가 간다(2026-10-29 실측에서 찾은 구멍). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({AgentE2EConfig.class, AgentCancelE2ETest.Pushes.class})
class AgentCancelE2ETest {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    /** 푸시는 기록만 한다 — APNs로 나가지 않는다. */
    @TestConfiguration
    static class Pushes {
        @Bean
        @Primary
        RecordingPushGateway cancelRecordingPushGateway(DeviceTokenRepository deviceTokens) {
            return new RecordingPushGateway(deviceTokens);
        }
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
    private RecordingPushGateway pushes;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> teams = new ArrayList<>();
    private final List<JsonNode> toolResults = new ArrayList<>();
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        model.reset();
        pushes.clear();
        toolResults.clear();
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?", team));
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("자동 모드에서 바로 지운 내 일정의 제안은 그 일정을 대상으로 들고 수락됨이다")
    void anAutoAppliedCancelKeepsItsTargetAndIsAccepted() throws Exception {
        automatic(alice);
        String pilates = createSchedule(alice, "필라테스");
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"필라테스 일정 지워 줘\"}")))
                .then(request -> calls(call("search_schedules", "{\"query\":\"필라테스\",\"period\":\"upcoming\"}")))
                .then(request -> calls(
                        call("propose_cancel", "{\"schedule\":\"" + firstRefIn(request) + "\",\"confidence\":95}")))
                .then(request -> AgentModelReply.answer("지웠어요"))
                .then(request -> AgentModelReply.answer("필라테스 일정을 지웠어요."));
        String job = submit(alice, "필라테스 일정 지워 줘");
        runInterpretationJob.run(UUID.fromString(job));

        JsonNode made = json.readTree(
                get("/v1/interpretation-jobs/" + job + "/proposals", alice).getBody());
        assertThat(made.size()).as(made.toString()).isOne();
        JsonNode cancel = made.get(0);
        assertThat(cancel.path("type").asText()).isEqualTo("CANCEL");
        assertThat(cancel.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(cancel.path("targetScheduleIds").toString())
                .as("앱이 무엇을 지웠는지 그린다")
                .isEqualTo("[\"" + pilates + "\"]");
        assertThat(get("/v1/schedules/" + pilates, alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> undone =
                post("/v1/schedule-proposals/" + cancel.path("id").asText() + "/undo", alice, "");

        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(get("/v1/schedules/" + pilates, alice).getStatusCode())
                .as("되돌리면 지운 일정이 돌아온다")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("모임 일정 지우기는 모임 에이전트의 취소 카드다 — 자동 모드에 확신 95여도 묻고, 확인하면 지워지고 참여자에게 알림이 간다")
    void aGroupScheduleCancelIsAlwaysACardAndConfirmingTellsTheParticipants() throws Exception {
        UUID team = createTeam(alice, "E2E러닝크루");
        addMember(team, bob);
        String run = createTeamSchedule(alice, team, "토요일 러닝");
        answerJoin(bob, run);
        pushes.clear();
        automatic(alice);

        String job = teamCancelTurn(alice, "러닝크루 토요일 러닝 일정 지워 줘");

        JsonNode made = json.readTree(
                get("/v1/interpretation-jobs/" + job + "/proposals", alice).getBody());
        assertThat(made.size()).as(made.toString()).isOne();
        JsonNode cancel = made.get(0);
        assertThat(cancel.path("type").asText()).isEqualTo("CANCEL");
        assertThat(cancel.path("status").asText()).as("남에게 닿는 일정은 언제나 묻는다").isEqualTo("PENDING");
        assertThat(cancel.path("targetScheduleIds").toString()).isEqualTo("[\"" + run + "\"]");
        assertThat(toolResults.getLast().path("items").get(0).path("applied").asBoolean())
                .isFalse();
        assertThat(get("/v1/schedules/" + run, alice).getStatusCode())
                .as("누르기 전에는 지우지 않는다")
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<String> accepted =
                post("/v1/schedule-proposals/" + cancel.path("id").asText() + "/accept", alice, "{}");

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(get("/v1/schedules/" + run, alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(bob).isEmpty());
        assertThat(pushes.deliveriesTo(bob).getFirst().notification().body())
                .as("앱의 삭제와 같은 알림")
                .contains("삭제됐어요");
    }

    @Test
    @DisplayName("만든 사람이 아니면 모임 일정 취소 카드가 나오지 않고 일정은 그대로다")
    void onlyTheCreatorCanCancelAGroupSchedule() throws Exception {
        UUID team = createTeam(alice, "E2E등산모임");
        addMember(team, bob);
        String hike = createTeamSchedule(alice, team, "토요일 등산");
        answerJoin(bob, hike);
        automatic(bob);

        String job = teamCancelTurn(bob, "등산모임 토요일 등산 일정 지워 줘");

        assertThat(json.readTree(get("/v1/interpretation-jobs/" + job + "/proposals", bob)
                                .getBody())
                        .size())
                .isZero();
        assertThat(toolResults.getLast().path("not_proposed").asText()).isEqualTo("ONLY_THE_SCHEDULE_CREATOR_DELETES");
        assertThat(get("/v1/schedules/" + hike, alice).getStatusCode()).isEqualTo(HttpStatus.OK);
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

    private String createSchedule(UUID owner, String title) {
        LocalDate day = LocalDate.now(SEOUL).plusDays(2);
        ResponseEntity<String> created = post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\""
                        + day.atTime(19, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"endAt\":\"" + day.atTime(20, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"allDay\":false,\"timezone\":\"Asia/Seoul\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return idIn(created.getBody());
    }

    /** 안내 → 모임 에이전트(모임 목록 → 모임 일정 → 첫 일정의 취소, 확신 95) → 말 답. 취소 도구의 결과는 {@link #toolResults}에 남는다. */
    private String teamCancelTurn(UUID user, String said) {
        model.then(request -> calls(call("ask_team", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(call("list_team_schedules", "{\"team\":\"" + firstRefIn(request) + "\"}")))
                .then(request -> calls(
                        call("propose_cancel", "{\"schedule\":\"" + firstRefIn(request) + "\",\"confidence\":95}")))
                .then(request -> {
                    toolResults.add(lastResult(request));
                    return AgentModelReply.answer("결과");
                })
                .then(request -> AgentModelReply.answer("결과를 알려 드려요."));
        String job = submit(user, said);
        runInterpretationJob.run(UUID.fromString(job));
        return job;
    }

    private UUID createTeam(UUID owner, String name) {
        ResponseEntity<String> created = post("/v1/teams", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        UUID team = UUID.fromString(idIn(created.getBody()));
        teams.add(team);
        return team;
    }

    private void addMember(UUID team, UUID user) {
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                user);
    }

    private String createTeamSchedule(UUID owner, UUID team, String title) {
        LocalDate day = LocalDate.now(SEOUL).plusDays(3);
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\""
                        + day.atTime(7, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"endAt\":\"" + day.atTime(8, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryType\":\"PLAIN\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return idIn(created.getBody());
    }

    private void answerJoin(UUID user, String schedule) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> answered = http.exchange(
                "/v1/schedules/" + schedule + "/team/answer",
                HttpMethod.PUT,
                new HttpEntity<>("{\"answer\":\"JOIN\"}", headers),
                String.class);
        assertThat(answered.getStatusCode()).as(answered.getBody()).isEqualTo(HttpStatus.OK);
    }

    private JsonNode lastResult(AgentModelRequest request) {
        try {
            return json.readTree(request.messages().getLast().text());
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    /** 마지막 도구 결과의 첫 참조. */
    private String firstRefIn(AgentModelRequest request) {
        try {
            return json.readTree(request.messages().getLast().text())
                    .path("items")
                    .get(0)
                    .path("ref")
                    .asText();
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    private static void awaitUntil(Duration limit, BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + limit.toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("waited too long").isLessThan(until);
            Thread.sleep(50);
        }
    }

    private String idIn(String body) {
        Matcher matcher = ID.matcher(body);
        assertThat(matcher.find()).as(body).isTrue();
        return matcher.group(1);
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
