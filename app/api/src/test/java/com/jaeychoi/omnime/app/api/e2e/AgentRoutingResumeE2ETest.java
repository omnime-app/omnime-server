package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 앞문이 이 턴을 하던 일의 주인에게 보낸다(2026-11-02 실측 두 문항, 2/2 실패) — 실제 앞문·도구·관문·대화 표·세션 자리에 모델만 대역이다. 판정 모델(Jev)은
 * 실측에서 낸 판정을 그대로 낸다(말마다 정해 둔다).
 *
 * <ul>
 *   <li>{@code card-edit-team-corrected} — "러닝크루 이름 러닝으로 바꿔 줘"를 판정이 일정 바꾸기로 확신해도 모임 에이전트가 받고, "아니 러닝클럽으로"도
 *       카드를 만든 모임 에이전트가 받아 카드가 러닝클럽 하나로 남는다. 카드가 기다려도 새 일정은 일정 에이전트다.
 *   <li>{@code roster-session-switch-resume} — 근무표 만들기 세션 뒤 딴 일(미용실 카드)을 하고 "아까 근무표 이어서 할게, A 규칙으로"라고 하면 근무
 *       에이전트가 세션을 A 규칙으로 잇는다. 세션이 열려 있어도 미용실 카드를 고치는 말은 일정 에이전트다.
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentRoutingResumeE2ETest.Models.class)
class AgentRoutingResumeE2ETest {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 바깥 모델만 대역 — 에이전트 모델은 대본, 판정 모델은 말마다 정해 둔 판정(없으면 확신 낮음 → 안내). */
    @TestConfiguration
    static class Models {

        @Bean
        @Primary
        ReplayingAgentModel replayingAgentModel() {
            return new ReplayingAgentModel();
        }

        @Bean
        Routes routes() {
            return new Routes();
        }

        @Bean
        @Primary
        DecisionGateway scriptedDecisionGateway(Routes routes) {
            return request -> {
                String input = request.state().substring(request.state().lastIndexOf("INPUT: ") + "INPUT: ".length());
                routes.asked.add(input);
                Decision.Answer action = routes.choices.getOrDefault(input, new Decision.Answer("NONE", 0.0, null));
                return new Decision(
                        Map.of(
                                "action", action,
                                "mixed", new Decision.Answer(null, 0, 0.0),
                                "relevant", new Decision.Answer(null, 0, 0.9)),
                        "e2e-stub",
                        AiUsage.unreported());
            };
        }
    }

    /** 판정 모델의 대본 — 말 그대로를 열쇠로 판정을 정하고, 물어본 말을 남긴다. */
    static final class Routes {
        final Map<String, Decision.Answer> choices = new ConcurrentHashMap<>();
        final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());

        void reset() {
            choices.clear();
            asked.clear();
        }

        void sure(String text, String choice) {
            choices.put(text, new Decision.Answer(choice, 0.95, null));
        }
    }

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
    private Routes routes;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    @Autowired
    private ConversationDrafts conversationDrafts;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> people = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();
    private UUID me;

    @BeforeEach
    void setUp() {
        model.reset();
        routes.reset();
        me = newUser("나");
    }

    @AfterEach
    void tearDown() {
        for (String team : teams) {
            TeamCleanup.delete(jdbc, "id = ?::uuid", team);
        }
        for (UUID person : people) {
            jdbc.update("DELETE FROM users WHERE id = ?", person);
        }
    }

    @Test
    @DisplayName("모임 이름 바꾸기는 판정이 일정 바꾸기여도 모임 에이전트가, 고쳐 말하기는 카드를 만든 모임 에이전트가 받는다")
    void aGroupRenameAndItsCorrectionStayWithTheTeamAgent() {
        teams.add(team("러닝크루"));
        // 실측(11-02): 판정은 두 말 모두 일정 바꾸기로 확신했다.
        routes.sure("러닝크루 이름 러닝으로 바꿔 줘", "MODIFY");
        routes.sure("아니 러닝클럽으로", "MODIFY");
        routes.sure("내일 3시 치과 넣어 줘", "CREATE");

        model.then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"러닝\"}")))
                .then(request -> AgentModelReply.answer("이름을 러닝으로 바꾸는 카드를 만들었어요."));
        turn("러닝크루 이름 러닝으로 바꿔 줘");

        assertThat(model.requests().getFirst().agentKey()).isEqualTo("team");
        assertThat(editTeamNames()).containsExactly("러닝");

        model.reset();
        model.then(request -> calls(call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"러닝클럽\"}")))
                .then(request -> AgentModelReply.answer("러닝클럽으로 고친 카드를 만들었어요."));
        turn("아니 러닝클럽으로");

        assertThat(model.requests().getFirst().agentKey())
                .as("기다리는 카드를 만든 에이전트")
                .isEqualTo("team");
        assertThat(routes.asked).as("고쳐 말하기는 판정 전에 코드가 가른다").doesNotContain("아니 러닝클럽으로");
        assertThat(editTeamNames()).as("옛 카드는 닫히고 고친 카드 하나").containsExactly("러닝클럽");

        model.reset();
        model.then(request -> AgentModelReply.answer("치과를 넣을게요."));
        turn("내일 3시 치과 넣어 줘");

        assertThat(model.requests().getFirst().agentKey())
                .as("모임 카드가 기다려도 새 일정은 판정대로 일정 에이전트")
                .isEqualTo("schedule");
    }

    @Test
    @DisplayName("근무표 만들기 세션은 딴 일의 카드 뒤에도 '아까 근무표 이어서'로 근무 에이전트가 잇는다")
    void anOpenRosterSessionResumesAfterADetourCard() {
        String cafe = team("카페팀");
        teams.add(cafe);
        rule(cafe, "A 규칙");
        rule(cafe, "B 규칙");
        LocalDate tomorrow = LocalDate.now(SEOUL).plusDays(1);
        int year = LocalDate.now(SEOUL).plusMonths(1).getYear();
        routes.sure("12월 근무표 짜 줘", "ROSTER");
        // 실측(11-02): 미용실은 안내가 받았다(판정 확신 낮음). 이어서 말은 판정 전에 "아까"로 일정 카드의 주인에게 갔다.
        routes.sure("아까 근무표 이어서 할게, A 규칙으로", "MODIFY");
        routes.sure("아니 미용실은 4시로", "MODIFY");

        model.then(request -> calls(
                        call("roster_session_set", "{\"from\":\"" + year + "-12-01\",\"to\":\"" + year + "-12-31\"}")))
                .then(request -> AgentModelReply.answer("어느 근무 규칙으로 만들까요?"));
        turn("12월 근무표 짜 줘");
        assertThat(model.requests().getFirst().agentKey()).isEqualTo("roster");
        assertThat(session()).as("세션이 열렸다").isNotNull();

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"내일 오후 3시 미용실 넣어 줘\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"미용실\",\"start\":\"" + tomorrow + "T15:00\",\"confidence\":95}]}")))
                .then(request -> AgentModelReply.answer("미용실 일정을 제안했어요."))
                .then(request -> AgentModelReply.answer("아래 카드에서 확인해 주세요."));
        turn("내일 오후 3시 미용실 넣어 줘");
        assertThat(model.requests().get(1).agentKey()).isEqualTo("schedule");
        assertThat(model.requests().get(2).messages().getLast().text()).contains("waiting_because");

        model.reset();
        model.then(request -> calls(call("roster_session_set", "{\"rule\":\"A 규칙\"}")))
                .then(request -> AgentModelReply.answer("A 규칙으로 할게요. 누가 근무할까요?"));
        turn("아까 근무표 이어서 할게, A 규칙으로");

        assertThat(model.requests().getFirst().agentKey())
                .as("열린 세션의 주인 — 미용실 카드를 만든 일정 에이전트가 아니다")
                .isEqualTo("roster");
        assertThat(session().path("rule").path("name").asText()).isEqualTo("A 규칙");

        model.reset();
        model.then(request -> AgentModelReply.answer("미용실을 4시로 고칠게요."));
        turn("아니 미용실은 4시로");

        assertThat(model.requests().getFirst().agentKey())
                .as("세션이 열려 있어도 미용실 카드를 고치는 말은 일정 에이전트")
                .isEqualTo("schedule");
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    private List<String> editTeamNames() {
        List<String> names = new ArrayList<>();
        for (JsonNode card : read(send(me, HttpMethod.GET, "/v1/ai-actions", null))) {
            if (card.path("kind").asText().equals("edit_team")) {
                names.add(card.path("details").path("name").asText());
            }
        }
        return names;
    }

    private JsonNode session() {
        for (UUID conversation : jdbc.queryForList(
                "SELECT id FROM ai_conversations WHERE user_id = ? ORDER BY last_message_at DESC", UUID.class, me)) {
            var found = conversationDrafts.find(conversation, "roster-session");
            if (found.isPresent()) {
                return found.get();
            }
        }
        return null;
    }

    private String team(String name) {
        return read(post(me, "/v1/teams", "{\"name\":" + quote(name) + ",\"color\":\"#FF8A00\"}"))
                .at("/team/id")
                .asText();
    }

    private void rule(String team, String name) {
        String body =
                """
                {"name": "%s", "rules": {
                  "positions": [{"id": "barista", "name": "바리스타", "shortName": "바"}],
                  "shifts": [
                    {"id": "open", "name": "오픈", "code": "D", "start": "07:00", "end": "15:00", "breakMinutes": 60}],
                  "demand": [{"shiftId": "open", "positionId": "barista", "weekday": 1, "weekend": 1}],
                  "swap": {"enabled": true, "ownerApproval": true, "lockHours": 24}}}
                """
                        .formatted(name);
        idOf(post(me, "/v1/teams/" + team + "/roster-templates", body));
    }

    private void turn(String said) {
        ResponseEntity<String> sent =
                post(me, "/v1/schedule-interpretations", "{\"text\":" + quote(said) + "}", HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        runInterpretationJob.run(UUID.fromString(matcher.group(1)));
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

    private UUID newUser(String nickname) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                nickname + "-" + id.toString().substring(0, 6));
        people.add(id);
        return id;
    }

    private String idOf(ResponseEntity<String> response) {
        return read(response).path("id").asText();
    }

    private JsonNode read(ResponseEntity<String> response) {
        try {
            return json.readTree(response.getBody());
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    private String quote(String text) {
        try {
            return json.writeValueAsString(text);
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    private ResponseEntity<String> post(UUID user, String path, String body) {
        ResponseEntity<String> sent = send(user, HttpMethod.POST, path, body);
        assertThat(sent.getStatusCode().is2xxSuccessful()).as(sent.getBody()).isTrue();
        return sent;
    }

    private ResponseEntity<String> post(UUID user, String path, String body, HttpStatus expected) {
        ResponseEntity<String> sent = send(user, HttpMethod.POST, path, body);
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(expected);
        return sent;
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(user).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }
}
