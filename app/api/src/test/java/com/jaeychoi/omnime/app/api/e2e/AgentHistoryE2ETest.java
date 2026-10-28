package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 보장: 대화를 이어 갈 때 앞 턴의 긴 도구 결과는 짧게 실린다 — 일정 목록 두 번이 앞 대화 상한을 채워 첫 사람 말을 밀어내지 않고, 줄인 결과의
 * 참조는 그대로 풀리며, 도구 호출마다 제 결과가 짝으로 남는다(2026-10-28). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentHistoryE2ETest {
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
    private UUID alice;

    @BeforeEach
    void setUp() {
        model.reset();
        alice = newUser();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM users WHERE id = ?", alice);
    }

    @Test
    @DisplayName("앞 턴의 긴 일정 목록은 짧게 실려 첫 사람 말이 남고, 줄인 결과의 참조로 다시 부를 수 있다")
    void longEarlierToolResultsNoLongerPushOutTheFirstUserTurn() {
        for (int i = 1; i <= 40; i++) {
            createSchedule(alice, "E2E 기록 일정 " + i + " 강남역 3번 출구 앞 건물 5층 회의실");
        }
        String listDay = "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}";
        model.then(request -> calls(call("list_schedules", listDay)))
                .then(request -> AgentModelReply.answer("4일에는 일정이 마흔 개예요."));
        turn("E2E 첫 말 4일 일정 알려 줘");
        model.reset();
        model.then(request -> calls(call("list_schedules", listDay)))
                .then(request -> AgentModelReply.answer("다시 봐도 마흔 개예요."));
        turn("E2E 둘째 말 다시 봐 줘");
        model.reset();
        model.then(request -> calls(call("get_schedule", "{\"schedule\":\"s1\"}")))
                .then(request -> AgentModelReply.answer("첫 일정이에요."));
        turn("E2E 셋째 말 첫 번째 거 자세히");

        AgentModelRequest third = model.requests().getFirst();
        List<AgentMessage> sent = third.messages();
        assertThat(sent.stream().filter(message -> message.role() == AgentMessage.Role.USER))
                .extracting(AgentMessage::text)
                .containsExactly("E2E 첫 말 4일 일정 알려 줘", "E2E 둘째 말 다시 봐 줘", "E2E 셋째 말 첫 번째 거 자세히");
        assertThat(sent.stream().filter(message -> message.role() == AgentMessage.Role.ASSISTANT))
                .extracting(AgentMessage::text)
                .contains("4일에는 일정이 마흔 개예요.", "다시 봐도 마흔 개예요.");
        List<AgentMessage> results = sent.stream()
                .filter(message -> message.role() == AgentMessage.Role.TOOL)
                .toList();
        assertThat(results).hasSize(2).allSatisfy(result -> assertThat(result.text())
                .hasSizeLessThanOrEqualTo(300)
                .startsWith("(shortened) list_schedules count=40:")
                .contains("s1 \"E2E 기록 일정"));
        Set<String> calledIds = sent.stream()
                .flatMap(message -> message.toolCalls().stream())
                .map(ToolCall::id)
                .collect(Collectors.toSet());
        Set<String> answeredIds = results.stream()
                .map(result -> result.toolCallId().orElseThrow())
                .collect(Collectors.toSet());
        assertThat(answeredIds).isEqualTo(calledIds);
        String reopened = model.requests().get(1).messages().getLast().text();
        assertThat(reopened).doesNotContain("NOT_FOUND").contains("E2E 기록 일정");
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    private void turn(String said) {
        runInterpretationJob.run(UUID.fromString(submit(alice, said)));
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

    private void createSchedule(UUID owner, String title) {
        ResponseEntity<String> created = post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"2026-11-04T10:00:00+09:00\","
                        + "\"endAt\":\"2026-11-04T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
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
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(user).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}
