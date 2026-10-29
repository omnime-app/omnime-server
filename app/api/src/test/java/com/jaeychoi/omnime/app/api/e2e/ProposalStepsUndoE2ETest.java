package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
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

/**
 * 보장: 제안으로 고친 하위 작업은 되돌리면 고치기 직전 목록으로 돌아온다. 단, 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤으면(반복 일정은 다른
 * 회차의 체크까지) 409 {@code STEPS_CHANGED}로 거절한다. 기한·남의 제안·두 번 되돌리기는 취소 되돌리기와 같다(2026-10-29). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class ProposalStepsUndoE2ETest {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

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
    private final List<UUID> users = new ArrayList<>();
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
        users.forEach(user -> jdbc.update("DELETE FROM users WHERE id = ?", user));
    }

    @Test
    @DisplayName("자동으로 고친 하위 작업은 그 사람만 한 번 되돌리고, 고치기 직전 목록(이름·줄·체크)으로 돌아온다")
    void anAutoAppliedEditIsUndoneToTheListBeforeIt() throws Exception {
        automatic(alice);
        String report = todoWithSteps(alice, "E2E 보고서", false, "초안", "검토", "표");
        String job = editSteps(
                alice, "보고서", "\"rename\":[\"초안=>초안 쓰기\"],\"remove\":[\"표\"],\"check\":[\"검토\"],\"add\":[\"제출\"]");

        assertThat(stepsOf(alice, report, null)).containsExactly("초안 쓰기:false", "검토:true", "제출:false");
        JsonNode proposal = onlyProposalOf(alice, job);
        assertThat(proposal.path("type").asText()).isEqualTo("EDIT_STEPS");
        assertThat(proposal.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(proposal.path("undoableUntil").isTextual())
                .as("앱이 [되돌리기]를 그리는 칸")
                .isTrue();
        String undo = "/v1/schedule-proposals/" + proposal.path("id").asText() + "/undo";

        assertThat(post(undo, bob, "").getStatusCode()).as("남의 제안").isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> undone = post(undo, alice, "");

        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(undone.getBody())
                        .path("schedules")
                        .get(0)
                        .path("id")
                        .asText())
                .isEqualTo(report);
        assertThat(stepsOf(alice, report, null)).containsExactly("초안:false", "검토:false", "표:false");
        JsonNode after = onlyProposalOf(alice, job);
        assertThat(after.path("revertedAt").isTextual()).isTrue();
        assertThat(after.path("undoableUntil").isMissingNode()
                        || after.path("undoableUntil").isNull())
                .isTrue();
        ResponseEntity<String> again = post(undo, alice, "");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody()).contains("ALREADY_REVERTED");
    }

    @Test
    @DisplayName("고친 뒤에 체크 하나라도 바뀌었으면 되돌리지 않는다 — 409 STEPS_CHANGED, 목록과 제안은 그대로")
    void refusesOnceTheStepsChangedAfterTheEdit() throws Exception {
        automatic(alice);
        String report = todoWithSteps(alice, "E2E 기획서", false, "초안", "검토");
        String job = editSteps(alice, "기획서", "\"add\":[\"제출\"]");
        JsonNode proposal = onlyProposalOf(alice, job);
        check(alice, report, stepIdOf(alice, report, "초안", null), true, null);

        ResponseEntity<String> undo =
                post("/v1/schedule-proposals/" + proposal.path("id").asText() + "/undo", alice, "");

        assertThat(undo.getStatusCode()).as(undo.getBody()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode body = json.readTree(undo.getBody());
        assertThat(body.path("code").asText()).isEqualTo("STEPS_CHANGED");
        assertThat(body.path("message").asText()).isEqualTo("하위 작업이 그 뒤에 바뀌어 되돌릴 수 없어요.");
        assertThat(stepsOf(alice, report, null)).containsExactly("초안:true", "검토:false", "제출:false");
        assertThat(onlyProposalOf(alice, job).path("status").asText()).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("반복 일정은 다른 회차의 체크도 '그 뒤의 수정'이다 — 그 체크를 풀어 고친 직후와 같아지면 되돌리기가 다시 된다")
    void aRepeatingScheduleWatchesEveryOccurrencesChecks() throws Exception {
        String laundry = todoWithSteps(alice, "E2E 빨래", true, "세탁", "건조");
        String job = editSteps(alice, "빨래", "\"check\":[\"세탁\"]");
        LocalDate current = firstOccurrence();
        LocalDate next = current.plusWeeks(1);
        String id = onlyProposalOf(alice, job).path("id").asText();
        // 반복 일정의 하위 작업 고치기는 자동 모드여도 확인을 받는다 — 사람이 카드를 눌러 반영한다.
        ResponseEntity<String> accepted = post("/v1/schedule-proposals/" + id + "/accept", alice, "{}");
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(stepsOf(alice, laundry, current)).containsExactly("세탁:true", "건조:false");
        String undo = "/v1/schedule-proposals/" + id + "/undo";
        String dry = stepIdOf(alice, laundry, "건조", next);

        check(alice, laundry, dry, true, next);
        ResponseEntity<String> refused = post(undo, alice, "");

        assertThat(refused.getStatusCode()).as(refused.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getBody()).contains("STEPS_CHANGED");
        assertThat(stepsOf(alice, laundry, current)).containsExactly("세탁:true", "건조:false");

        check(alice, laundry, dry, false, next);
        ResponseEntity<String> undone = post(undo, alice, "");

        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(stepsOf(alice, laundry, current)).containsExactly("세탁:false", "건조:false");
        assertThat(stepsOf(alice, laundry, next)).containsExactly("세탁:false", "건조:false");
    }

    @Test
    @DisplayName("기한(undoableUntil)이 지나면 409 UNDO_EXPIRED — 목록은 고친 그대로")
    void refusesOnceTheWindowHasPassed() throws Exception {
        automatic(alice);
        String report = todoWithSteps(alice, "E2E 정산", false, "영수증");
        String job = editSteps(alice, "정산", "\"add\":[\"송금\"]");
        String id = onlyProposalOf(alice, job).path("id").asText();
        jdbc.update("UPDATE interpretations SET undoable_until = now() - interval '1 minute' WHERE id = ?::uuid", id);

        ResponseEntity<String> undo = post("/v1/schedule-proposals/" + id + "/undo", alice, "");

        assertThat(undo.getStatusCode()).as(undo.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(undo.getBody()).contains("UNDO_EXPIRED");
        assertThat(stepsOf(alice, report, null)).containsExactly("영수증:false", "송금:false");
    }

    @Test
    @DisplayName("사람이 확인 카드로 반영한 하위 작업 고치기도 같은 규칙으로 되돌린다. 반영 전에는 되돌릴 것이 없다")
    void aConfirmedEditFollowsTheSameRule() throws Exception {
        String report = todoWithSteps(alice, "E2E 발표", false, "자료", "리허설");
        String job = editSteps(alice, "발표", "\"check\":[\"리허설\"],\"remove\":[\"자료\"]");
        JsonNode waiting = onlyProposalOf(alice, job);
        assertThat(waiting.path("status").asText()).as("수동 모드").isEqualTo("PENDING");
        assertThat(waiting.path("undoableUntil").isTextual()).isFalse();
        String id = waiting.path("id").asText();
        ResponseEntity<String> early = post("/v1/schedule-proposals/" + id + "/undo", alice, "");
        assertThat(early.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(early.getBody()).contains("NOT_UNDOABLE");

        ResponseEntity<String> accepted = post("/v1/schedule-proposals/" + id + "/accept", alice, "{}");
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(stepsOf(alice, report, null)).containsExactly("리허설:true");
        assertThat(onlyProposalOf(alice, job).path("undoableUntil").isTextual()).isTrue();

        ResponseEntity<String> undone = post("/v1/schedule-proposals/" + id + "/undo", alice, "");

        assertThat(undone.getStatusCode()).as(undone.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(stepsOf(alice, report, null)).containsExactly("자료:false", "리허설:false");
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** 안내 → 일정 에이전트(찾기 → 하위 작업 제안, 확신 95) → 말 답. 요청 id를 돌려준다. */
    private String editSteps(UUID user, String query, String changes) {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + query + " 하위 작업\"}")))
                .then(request -> calls(call("search_schedules", "{\"query\":\"" + query + "\",\"period\":\"all\"}")))
                .then(request -> calls(call(
                        "propose_steps",
                        "{\"schedule\":\"" + firstRefIn(request) + "\"," + changes + ",\"confidence\":95}")))
                .then(request -> AgentModelReply.answer("하위 작업 제안"))
                .then(request -> AgentModelReply.answer("하위 작업을 고쳤어요."));
        String job = submit(user, query + " 하위 작업 고쳐 줘");
        runInterpretationJob.run(UUID.fromString(job));
        return job;
    }

    private JsonNode onlyProposalOf(UUID user, String job) throws Exception {
        JsonNode cards = json.readTree(
                get("/v1/interpretation-jobs/" + job + "/proposals", user).getBody());
        assertThat(cards.size()).as(cards.toString()).isEqualTo(1);
        return cards.get(0);
    }

    /** 할 일 종류에 하위 작업을 단 일정. 반복이면 다음 주 수요일부터 매주다. */
    private String todoWithSteps(UUID owner, String title, boolean weekly, String... steps) {
        UUID todo = createCategory(owner, title + " 종류");
        LocalDate start = firstOccurrence();
        String body = "{\"title\":\"" + title + "\",\"startAt\":\"" + start + "T10:00:00+09:00\",\"endAt\":\"" + start
                + "T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryId\":\"" + todo + "\""
                + (weekly ? ",\"recurrence\":\"WEEKLY\"" : "") + "}";
        ResponseEntity<String> created = post("/v1/schedules", owner, body);
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        Matcher matcher = ID.matcher(created.getBody());
        assertThat(matcher.find()).isTrue();
        String id = matcher.group(1);
        HttpHeaders headers = bearer(owner);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String titles = String.join("\",\"", steps);
        ResponseEntity<String> put = http.exchange(
                "/v1/schedules/" + id + "/steps",
                HttpMethod.PUT,
                new HttpEntity<>("{\"titles\":[\"" + titles + "\"]}", headers),
                String.class);
        assertThat(put.getStatusCode().is2xxSuccessful()).as(put.getBody()).isTrue();
        return id;
    }

    /** 다음 주 수요일 — 오늘이 언제든 "지금 회차"가 첫 회차다. */
    private static LocalDate firstOccurrence() {
        LocalDate today = LocalDate.now(SEOUL);
        return today.plusDays(7 + Math.floorMod(3 - today.getDayOfWeek().getValue(), 7));
    }

    private UUID createCategory(UUID owner, String name) {
        ResponseEntity<String> created =
                post("/v1/categories", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\",\"type\":\"TODO\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        Matcher matcher = ID.matcher(created.getBody());
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
    }

    /** "제목:해냄" 목록. 반복 일정이면 그 회차의 체크다. */
    private List<String> stepsOf(UUID user, String schedule, LocalDate occurrence) throws Exception {
        List<String> lines = new ArrayList<>();
        for (JsonNode step : detail(user, schedule, occurrence).path("steps")) {
            lines.add(step.path("title").asText() + ":" + step.path("done").asBoolean());
        }
        return lines;
    }

    private String stepIdOf(UUID user, String schedule, String title, LocalDate occurrence) throws Exception {
        for (JsonNode step : detail(user, schedule, occurrence).path("steps")) {
            if (title.equals(step.path("title").asText())) {
                return step.path("id").asText();
            }
        }
        throw new IllegalStateException("no step " + title);
    }

    private JsonNode detail(UUID user, String schedule, LocalDate occurrence) throws Exception {
        String path = "/v1/schedules/" + schedule + (occurrence == null ? "" : "?occurrenceDate=" + occurrence);
        ResponseEntity<String> found = get(path, user);
        assertThat(found.getStatusCode()).as(found.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(found.getBody());
    }

    private void check(UUID user, String schedule, String stepId, boolean done, LocalDate occurrence) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body =
                "{\"done\":" + done + (occurrence == null ? "" : ",\"occurrenceDate\":\"" + occurrence + "\"") + "}";
        ResponseEntity<String> patched = http.exchange(
                "/v1/schedules/" + schedule + "/steps/" + stepId,
                HttpMethod.PATCH,
                new HttpEntity<>(body, headers),
                String.class);
        assertThat(patched.getStatusCode().is2xxSuccessful())
                .as(patched.getBody())
                .isTrue();
    }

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
        users.add(id);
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
