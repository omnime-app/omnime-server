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
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 앞문이 이 턴을 하던 일의 주인에게 보낸다 — 실제 앞문·도구·관문·대화 표에 모델만 대역이다. 판정 모델(Jev)은 말마다 정해 둔 판정을 낸다.
 *
 * <ul>
 *   <li>{@code card-edit-team-corrected}(2026-11-02 실측) — "러닝크루 이름 러닝으로 바꿔 줘"를 판정이 일정 바꾸기로 확신해도 모임 에이전트가 받는다.
 *       모임 관리는 Omni 밖 일이라(2026-11-06) 모임 에이전트는 화면을 알려 줄 뿐 카드를 만들지 않는다
 *   <li>앞 카드를 고쳐 말하면("아니 4시로") 판정 전에 카드를 만든 일정 에이전트가 받는다
 *   <li>Omni 밖 일(2026-11-06) — 모임장 넘기기·근무표·공유·메모장·설정은 판정이 확신하면 모델 없이 그 화면을 알려 주는 한 줄로 답한다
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
    @DisplayName("모임 이름 바꾸기는 판정이 일정 바꾸기여도 모임 에이전트가 받는다")
    void aGroupRenameGoesToTheTeamAgent() {
        teams.add(team("러닝크루"));
        // 실측(11-02): 판정은 일정 바꾸기로 확신했다.
        routes.sure("러닝크루 이름 러닝으로 바꿔 줘", "MODIFY");

        model.then(request -> AgentModelReply.answer("모임 관리는 Omni가 하지 않아요. ‘함께’ 탭의 모임 화면에서 할 수 있어요."));
        turn("러닝크루 이름 러닝으로 바꿔 줘");

        assertThat(model.requests().getFirst().agentKey()).isEqualTo("team");
        assertThat(model.requests().getFirst().tools())
                .as("모임 에이전트에 모임 관리 도구가 없다")
                .noneMatch(tool -> tool.name().equals("propose_edit_team"));
    }

    @Test
    @DisplayName("기다리는 일정 카드를 고쳐 말하면 판정 전에 카드를 만든 일정 에이전트가 받는다")
    void aCorrectionOfAWaitingCardStaysWithTheScheduleAgent() {
        LocalDate tomorrow = LocalDate.now(SEOUL).plusDays(1);
        routes.sure("내일 오후 3시 미용실 넣어 줘", "CREATE");

        model.then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"미용실\",\"start\":\"" + tomorrow + "T15:00\",\"confidence\":95}]}")))
                .then(request -> AgentModelReply.answer("미용실 일정을 제안했어요."));
        turn("내일 오후 3시 미용실 넣어 줘");
        assertThat(model.requests().getFirst().agentKey()).isEqualTo("schedule");

        model.reset();
        model.then(request -> AgentModelReply.answer("미용실을 4시로 고칠게요."));
        turn("아니 미용실은 4시로");

        assertThat(model.requests().getFirst().agentKey()).isEqualTo("schedule");
        assertThat(routes.asked).as("고쳐 말하기는 판정 전에 코드가 가른다").doesNotContain("아니 미용실은 4시로");
    }

    @Test
    @DisplayName("Omni 밖 일은 모델 없이 그 화면을 알려 주는 한 줄로 답한다")
    void workOutsideOmniIsAnsweredWithItsLineWithoutAModel() {
        Map<String, String> said = Map.of(
                "러닝클럽 모임장 민수한테 넘겨 줘", "GROUP_ADMIN",
                "12월 근무표 짜 줘", "ROSTER",
                "치과 일정 민지한테 공유해 줘", "SHARE",
                "우유 사기 메모해 줘", "MEMO",
                "알림 꺼 줘", "SETTINGS");
        said.forEach(routes::sure);

        said.forEach((text, choice) -> turn(text));

        assertThat(model.requests()).as("에이전트 모델을 부르지 않았다").isEmpty();
        String conversation =
                send(me, HttpMethod.GET, "/v1/ai-conversation", null).getBody();
        assertThat(conversation)
                .contains(
                        "모임 관리는 Omni가 하지 않아요. ‘함께’ 탭의 모임 화면에서 할 수 있어요.",
                        "근무표는 Omni가 하지 않아요. 모임 화면의 ‘근무표’에서 할 수 있어요.",
                        "일정 공유는 Omni가 하지 않아요. 일정의 ‘공유’ 메뉴에서 할 수 있어요.",
                        "메모장은 Omni가 다루지 않아요. 입력창의 ‘메모장’에서 쓸 수 있어요.",
                        "설정은 Omni가 바꾸지 않아요. ‘설정’ 탭에서 바꿀 수 있어요.");
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    private String team(String name) {
        return read(post(me, "/v1/teams", "{\"name\":" + quote(name) + ",\"color\":\"#FF8A00\"}"))
                .at("/team/id")
                .asText();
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
