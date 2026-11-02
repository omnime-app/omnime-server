package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: Omni가 음력으로 말한 일정을 진짜 음력 일정으로 만든다 — 모델은 말한 그대로("음력 9월 20일") 적고, 서버가 음력 달 자료로 양력 날을 찾아 제안에
 * 음력 날을 달고, 수락·자동 반영·고쳐 말하기·바꾸기가 일정의 음력 곁 줄까지 맞춘다. 모델만 대역이다(실제 AI를 부르지 않는다).
 *
 * <p>시험은 실제 시계로 돈다 — 기대하는 날은 같은 음력 달 자료({@link ScheduleLunar})로 센다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class LunarAgentE2ETest {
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
    private final List<UUID> teams = new ArrayList<>();
    private UUID alice;

    @BeforeEach
    void setUp() {
        model.reset();
        alice = newUser();
    }

    @AfterEach
    void tearDown() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?", team));
        jdbc.update("DELETE FROM users WHERE id = ?", alice);
    }

    @Test
    @DisplayName("\"엄마 생신 음력 9월 20일\" — 매년 음력 기념일 제안이 되고, 수락하면 일정이 음력 곁 줄을 갖고 해마다 음력 날에 돈다")
    void aLunarBirthdayBecomesAYearlyLunarAnniversary() throws Exception {
        scheduleTurn(
                "엄마 생신 음력 9월 20일 넣어 줘",
                call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"엄마 생신\",\"start\":\"음력 9월 20일\",\"kind\":\"ANNIVERSARY\","
                                + "\"confidence\":70}]}"));

        JsonNode proposal = onlyPending(alice);
        JsonNode proposed = proposal.path("proposedSchedule");
        LocalDate first = korean(9, 20, false).nextOnOrAfter(today()).orElseThrow();
        assertThat(proposed.path("kind").asText()).isEqualTo("ANNIVERSARY");
        assertThat(proposed.path("recurrence").asText()).isEqualTo("YEARLY");
        assertThat(proposed.path("allDay").asBoolean()).isTrue();
        assertThat(dayOf(proposed.path("startAt"))).isEqualTo(first);
        assertThat(proposed.path("lunar").toString())
                .isEqualTo("{\"calendar\":\"KOREAN\",\"month\":9,\"day\":20,\"leap\":false}");
        assertThat(proposed.path("description").isNull()
                        || proposed.path("description").isMissingNode())
                .isTrue();

        JsonNode accepted = accept(proposal.path("id").asText(), "{}");
        JsonNode schedule = accepted.path("schedules").get(0);
        String id = schedule.path("id").asText();
        assertThat(schedule.path("lunar").path("month").asInt()).isEqualTo(9);
        assertThat(lunarRow(id)).containsEntry("lunar_month", 9).containsEntry("lunar_day", 20);
        // 다음 해 회차는 그해의 음력 9월 20일이다 — 양력 같은 날이 아니다.
        int lunarYear = korean(9, 20, false).lunarYearOf(first).orElseThrow();
        LocalDate next = korean(9, 20, false).yearlyIn(lunarYear + 1).orElseThrow();
        // 양력 같은 날 언저리(앞뒤 40일)에는 그 해의 음력 날 하나만 있다.
        assertThat(occurrenceDates(id, next.minusDays(40), next.plusDays(40))).containsExactly(next.toString());
    }

    @Test
    @DisplayName("한 말에 음력 생신과 양력 생신이 같이 들면 음력 것만 음력이다 — 양력 기념일을 음력 날로 덮지 않는다")
    void aSolarBirthdaySaidBesideALunarOneStaysSolar() throws Exception {
        scheduleTurn(
                "엄마 생신 음력 9월 20일, 아빠 생신 3월 5일 넣어 줘",
                call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"엄마 생신\",\"start\":\"음력 9월 20일\",\"kind\":\"ANNIVERSARY\","
                                + "\"confidence\":70},{\"title\":\"아빠 생신\",\"start\":\"2027-03-05\","
                                + "\"kind\":\"ANNIVERSARY\",\"confidence\":70}]}"));

        JsonNode pending = pending(alice);
        assertThat(pending).hasSize(2);
        JsonNode mom = proposedTitled(pending, "엄마 생신");
        JsonNode dad = proposedTitled(pending, "아빠 생신");
        assertThat(dayOf(mom.path("startAt")))
                .isEqualTo(korean(9, 20, false).nextOnOrAfter(today()).orElseThrow());
        assertThat(mom.path("lunar").path("month").asInt()).isEqualTo(9);
        assertThat(mom.path("lunar").path("day").asInt()).isEqualTo(20);
        assertThat(dayOf(dad.path("startAt"))).isEqualTo(LocalDate.of(2027, 3, 5));
        assertThat(dad.path("lunar").isNull() || dad.path("lunar").isMissingNode())
                .as(dad.toString())
                .isTrue();
    }

    @Test
    @DisplayName("자동 모드에서 바로 넣어도 일정이 음력 날을 갖는다")
    void anAutoAppliedLunarAnniversaryKeepsItsLunarDate() throws Exception {
        automatic(alice);
        createCategory(alice, "기념일", "ANNIVERSARY");
        scheduleTurn(
                "할머니 기일 음력 윤6월 20일",
                call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"할머니 기일\",\"start\":\"음력 윤6월 20일\",\"kind\":\"ANNIVERSARY\","
                                + "\"confidence\":95}]}"));

        UUID schedule = jdbc.queryForObject("SELECT id FROM schedules WHERE user_id = ?", UUID.class, alice);
        // 매년이면 말한 그대로(윤6월) — 윤6월이 없는 해에는 엔진이 평달로 옮긴다.
        assertThat(lunarRow(schedule.toString()))
                .containsEntry("lunar_month", 6)
                .containsEntry("lunar_day", 20)
                .containsEntry("leap", true);
        LocalDate first = korean(6, 20, true).nextOnOrAfter(today()).orElseThrow();
        assertThat(jdbc.queryForObject("SELECT start_at FROM schedules WHERE id = ?", OffsetDateTime.class, schedule)
                        .atZoneSameInstant(SEOUL)
                        .toLocalDate())
                .isEqualTo(first);
    }

    @Test
    @DisplayName("한 번뿐인 음력 일정은 반복 없이 그 날 정확히, 말한 시각 그대로다")
    void aOneOffLunarScheduleKeepsTheTime() throws Exception {
        scheduleTurn(
                "음력 10월 1일 아침 10시에 절에 가기",
                call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"절에 가기\",\"start\":\"음력 10월 1일 10:00\",\"confidence\":70}]}"));

        JsonNode proposed = onlyPending(alice).path("proposedSchedule");
        LocalDate day = korean(10, 1, false).nextOnOrAfter(today()).orElseThrow();
        assertThat(proposed.path("recurrence").asText()).isEqualTo("NONE");
        assertThat(proposed.path("allDay").asBoolean()).isFalse();
        assertThat(OffsetDateTime.parse(proposed.path("startAt").asText())
                        .atZoneSameInstant(SEOUL)
                        .toLocalDateTime())
                .isEqualTo(day.atTime(10, 0));
        assertThat(proposed.path("lunar").path("month").asInt()).isEqualTo(10);
        assertThat(proposed.path("lunar").path("day").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("\"매달 음력 1일\"은 음력 달마다 도는 일정이다")
    void aMonthlyLunarDayRepeatsByLunarMonth() throws Exception {
        scheduleTurn(
                "매달 음력 1일 절에 가기",
                call("propose_creates", "{\"items\":[{\"title\":\"절에 가기\",\"start\":\"음력 1일\",\"confidence\":70}]}"));

        JsonNode proposed = onlyPending(alice).path("proposedSchedule");
        ScheduleLunar said = ScheduleLunar.nextDayOnOrAfter(LunarCalendarKind.KOREAN, 1, today())
                .orElseThrow();
        assertThat(proposed.path("recurrence").asText()).isEqualTo("MONTHLY");
        assertThat(proposed.path("lunar").path("month").asInt()).isEqualTo(said.month());
        assertThat(proposed.path("lunar").path("day").asInt()).isEqualTo(1);
        assertThat(dayOf(proposed.path("startAt")))
                .isEqualTo(said.nextOnOrAfter(today()).orElseThrow());
    }

    @Test
    @DisplayName("고쳐 말해 날을 옮긴 음력 카드는 새 날의 음력 날을 따른다")
    void aRevisedLunarCardFollowsTheMovedDay() throws Exception {
        LocalDate first = korean(9, 20, false).nextOnOrAfter(today()).orElseThrow();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"엄마 생신 음력 9월 20일\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"엄마 생신\",\"start\":\"음력 9월 20일\",\"kind\":\"ANNIVERSARY\","
                                + "\"confidence\":70}]}")))
                .then(request -> calls(call(
                        "propose_revision",
                        "{\"proposal\":\"p1\",\"new_date\":\"" + first.plusDays(1) + "\",\"confidence\":70}")))
                .then(request -> AgentModelReply.answer("고침"))
                .then(request -> AgentModelReply.answer("하루 뒤로 고쳤어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "엄마 생신 음력 9월 20일, 아니 하루 뒤")));

        JsonNode proposed = onlyPending(alice).path("proposedSchedule");
        assertThat(dayOf(proposed.path("startAt"))).isEqualTo(first.plusDays(1));
        assertThat(proposed.path("lunar").path("day").asInt()).isEqualTo(21);
    }

    @Test
    @DisplayName("음력 일정을 음력 날로 바꾸면 그 음력 날이 되고, 양력 날로 옮기면 새 날의 음력 날을 따른다 — 묵은 음력 줄이 남지 않는다")
    void changingALunarScheduleKeepsItsLunarRowFresh() throws Exception {
        String id = createLunarBirthday();

        scheduleChange(
                id,
                "엄마 생신 음력 9월 21일로 바꿔 줘",
                "{\"schedule\":\"s1\",\"whole_series\":true,\"new_date\":\"음력 9월 21일\",\"confidence\":90}");
        JsonNode change = onlyPending(alice);
        assertThat(change.path("proposedSchedule").path("lunar").path("day").asInt())
                .isEqualTo(21);
        accept(change.path("id").asText(), "{\"occurrenceScope\":\"ALL\"}");

        assertThat(lunarRow(id)).containsEntry("lunar_month", 9).containsEntry("lunar_day", 21);
        assertThat(startDayOf(id))
                .isEqualTo(korean(9, 21, false).nextOnOrAfter(today()).orElseThrow());

        LocalDate solar = startDayOf(id).plusDays(3);
        scheduleChange(
                id,
                "엄마 생신 " + solar + "로 옮겨 줘",
                "{\"schedule\":\"s1\",\"whole_series\":true,\"new_date\":\"" + solar + "\",\"confidence\":90}");
        accept(onlyPending(alice).path("id").asText(), "{\"occurrenceScope\":\"ALL\"}");

        ScheduleLunar onTheNewDay = ScheduleLunar.on(LunarCalendarKind.KOREAN, solar);
        assertThat(startDayOf(id)).isEqualTo(solar);
        assertThat(lunarRow(id))
                .containsEntry("lunar_month", onTheNewDay.month())
                .containsEntry("lunar_day", onTheNewDay.day());
    }

    @Test
    @DisplayName("[수정하기]로 고쳐 넣은 음력 카드는 앱이 보낸 음력 날로 들어간다")
    void anEditedAcceptCarriesTheAppsLunarDate() throws Exception {
        scheduleTurn(
                "엄마 생신 음력 9월 20일 넣어 줘",
                call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"엄마 생신\",\"start\":\"음력 9월 20일\",\"kind\":\"ANNIVERSARY\","
                                + "\"confidence\":70}]}"));
        JsonNode proposal = onlyPending(alice);
        JsonNode proposed = proposal.path("proposedSchedule");
        LocalDate first = dayOf(proposed.path("startAt"));

        ResponseEntity<String> edited = post(
                "/v1/schedule-proposals/" + proposal.path("id").asText() + "/accept-edited",
                alice,
                "{\"title\":\"어머니 생신\",\"startAt\":\""
                        + first.atStartOfDay(SEOUL).toOffsetDateTime()
                        + "\",\"endAt\":\""
                        + first.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime()
                        + "\",\"allDay\":true,\"timezone\":\"Asia/Seoul\",\"recurrence\":\"YEARLY\",\"lunar\":"
                        + proposed.path("lunar") + "}");

        assertThat(edited.getStatusCode()).as(edited.getBody()).isEqualTo(HttpStatus.OK);
        String id = json.readTree(edited.getBody())
                .path("schedules")
                .get(0)
                .path("id")
                .asText();
        assertThat(lunarRow(id)).containsEntry("lunar_month", 9).containsEntry("lunar_day", 20);
    }

    @Test
    @DisplayName("모임 일정 제안도 음력 날을 싣는다")
    void aGroupScheduleProposalCarriesTheLunarDate() {
        UUID team = createTeam(alice, "E2E음력모임");
        model.then(request -> calls(call("ask_team", "{\"task\":\"모임 시제 음력 10월 1일\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(call(
                        "propose_team_event",
                        "{\"team\":\"t1\",\"title\":\"시제\",\"start\":\"음력 10월 1일\",\"confidence\":80}")))
                .then(request -> AgentModelReply.answer("제안함"))
                .then(request -> AgentModelReply.answer("시제를 제안했어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "모임 시제 음력 10월 1일")));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT proposed_lunar_month::int AS proposed_lunar_month, proposed_lunar_day::int AS proposed_lunar_day"
                        + " FROM interpretations"
                        + " WHERE user_id = ? AND asked_team_id = ?",
                alice,
                team);
        assertThat(row).containsEntry("proposed_lunar_month", 10).containsEntry("proposed_lunar_day", 1);
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    private static ScheduleLunar korean(int month, int day, boolean leap) {
        return new ScheduleLunar(LunarCalendarKind.KOREAN, month, day, leap);
    }

    private static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    private static LocalDate dayOf(JsonNode at) {
        return OffsetDateTime.parse(at.asText()).atZoneSameInstant(SEOUL).toLocalDate();
    }

    /** 안내 → 일정 에이전트(주어진 호출) → 말 답. */
    private void scheduleTurn(String said, ToolCall proposing) {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(proposing))
                .then(request -> AgentModelReply.answer("제안함"))
                .then(request -> AgentModelReply.answer("제안했어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, said)));
    }

    /** 안내 → 일정 에이전트(그 일정의 첫 날 목록 → 바꾸기) → 말 답. */
    private void scheduleChange(String id, String said, String update) {
        LocalDate day = startDayOf(id);
        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_schedules", "{\"from\":\"" + day + "\",\"to\":\"" + day + "\"}")))
                .then(request -> calls(call("propose_update", update)))
                .then(request -> AgentModelReply.answer("제안함"))
                .then(request -> AgentModelReply.answer("바꾸기를 제안했어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, said)));
    }

    /** 다음 음력 9월 20일에 시작하는 매년 음력 생일(앱이 만든 것과 같다). */
    private String createLunarBirthday() throws Exception {
        LocalDate first = korean(9, 20, false).nextOnOrAfter(today()).orElseThrow();
        ResponseEntity<String> created = post(
                "/v1/schedules",
                alice,
                "{\"title\":\"엄마 생신\",\"startAt\":\""
                        + first.atStartOfDay(SEOUL).toOffsetDateTime() + "\",\"endAt\":\""
                        + first.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime()
                        + "\",\"allDay\":true,\"timezone\":\"Asia/Seoul\",\"recurrence\":\"YEARLY\","
                        + "\"lunar\":{\"calendar\":\"KOREAN\",\"month\":9,\"day\":20,\"leap\":false}}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return json.readTree(created.getBody()).path("id").asText();
    }

    private LocalDate startDayOf(String id) {
        return jdbc.queryForObject("SELECT start_at FROM schedules WHERE id = ?::uuid", OffsetDateTime.class, id)
                .atZoneSameInstant(SEOUL)
                .toLocalDate();
    }

    private Map<String, Object> lunarRow(String scheduleId) {
        return jdbc.queryForMap(
                "SELECT calendar, lunar_month::int AS lunar_month, lunar_day::int AS lunar_day, leap FROM schedule_lunar_dates"
                        + " WHERE schedule_id = ?::uuid",
                scheduleId);
    }

    private List<String> occurrenceDates(String scheduleId, LocalDate from, LocalDate to) throws Exception {
        List<String> dates = new ArrayList<>();
        ResponseEntity<String> found = get(
                "/v1/schedules/occurrences?from="
                        + from.atStartOfDay(SEOUL).toOffsetDateTime().toInstant() + "&to="
                        + to.atStartOfDay(SEOUL).toOffsetDateTime().toInstant(),
                alice);
        assertThat(found.getStatusCode().is2xxSuccessful()).as(found.getBody()).isTrue();
        for (JsonNode row : json.readTree(found.getBody())) {
            if (row.path("id").asText().equals(scheduleId)) {
                dates.add(row.path("occurrenceDate").asText());
            }
        }
        return dates;
    }

    private JsonNode pending(UUID user) throws Exception {
        ResponseEntity<String> found = get("/v1/schedule-proposals", user);
        assertThat(found.getStatusCode().is2xxSuccessful()).as(found.getBody()).isTrue();
        return json.readTree(found.getBody());
    }

    private static JsonNode proposedTitled(JsonNode proposals, String title) {
        for (JsonNode proposal : proposals) {
            if (proposal.path("proposedSchedule").path("title").asText().equals(title)) {
                return proposal.path("proposedSchedule");
            }
        }
        throw new AssertionError("no proposal titled " + title + " in " + proposals);
    }

    private JsonNode onlyPending(UUID user) throws Exception {
        ResponseEntity<String> found = get("/v1/schedule-proposals", user);
        assertThat(found.getStatusCode().is2xxSuccessful()).as(found.getBody()).isTrue();
        JsonNode pending = json.readTree(found.getBody());
        assertThat(pending).as(found.getBody()).hasSize(1);
        return pending.get(0);
    }

    private JsonNode accept(String proposalId, String body) throws Exception {
        ResponseEntity<String> accepted = post("/v1/schedule-proposals/" + proposalId + "/accept", alice, body);
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(accepted.getBody());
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

    private UUID createTeam(UUID owner, String name) {
        ResponseEntity<String> created = post("/v1/teams", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        UUID team = UUID.fromString(idIn(created.getBody()));
        teams.add(team);
        return team;
    }

    private void createCategory(UUID owner, String name, String type) {
        ResponseEntity<String> created = post(
                "/v1/categories", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\",\"type\":\"" + type + "\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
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
