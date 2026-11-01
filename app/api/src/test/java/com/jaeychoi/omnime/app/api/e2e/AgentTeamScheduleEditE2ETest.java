package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: Omni의 모임 일정 바꾸기(2026-10-29 실측: 모임 에이전트에 바꿀 도구가 없어 "기능이 없어요"로 끝났다). 모임 에이전트가 일정 에이전트와 같은
 * {@code propose_update}로 카드를 만들고 — 자동 모드에 확신 95여도 언제나 묻는다 — 누가 고칠 수 있는지는 앱의 수정과 같다: 만든 사람은 늘,
 * 참여자는 "참여자도 수정할 수 있어요"가 켜졌을 때만, 참여하지 않은 멤버·모임 밖 사람은 못 하고, 참여자 편집은 만든 사람만 바꾼다. 확인할 때
 * 다시 보므로 그사이 권한이 거둬지면 아무것도 바뀌지 않는다. 자기 알림은 참여자 편집이 꺼져 있어도 참여자가 바꾼다 — 앱의 수정과 같게 그 사람의
 * 멤버 줄에만 적는다(2026-10-29 결정). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentTeamScheduleEditE2ETest {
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
    private final List<JsonNode> toolResults = new ArrayList<>();
    private UUID alice;
    private UUID bob;
    private UUID carol;
    private UUID team;
    private String run;

    @BeforeEach
    void setUp() {
        model.reset();
        toolResults.clear();
        alice = newUser();
        bob = newUser();
        carol = newUser();
        team = createTeam(alice, "E2E러닝크루");
        addMember(team, bob);
        addMember(team, carol);
        run = createTeamSchedule(alice, team, "토요일 러닝");
        answerJoin(bob, run);
    }

    @AfterEach
    void tearDown() {
        teams.forEach(id -> TeamCleanup.delete(jdbc, "id = ?", id));
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", alice, bob, carol);
    }

    @Test
    @DisplayName("만든 사람이 바꾸면 자동 모드에 확신 95여도 카드이고, 확인하면 바뀐다")
    void theCreatorsChangeIsAlwaysACardAndConfirmingAppliesIt() throws Exception {
        automatic(alice);

        String job = teamUpdateTurn(alice, "러닝크루 토요일 러닝 9시로 바꿔 줘", "\"new_time\":\"09:00\"");

        JsonNode update = onlyProposal(job, alice);
        assertThat(update.path("status").asText()).as("남에게 닿는 일정은 언제나 묻는다").isEqualTo("PENDING");
        assertThat(update.path("targetScheduleIds").toString()).isEqualTo("[\"" + run + "\"]");
        assertThat(startHourOf(run)).as("누르기 전에는 바꾸지 않는다").isEqualTo(7);

        ResponseEntity<String> accepted = accept(update, alice);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(startHourOf(run)).isEqualTo(9);
    }

    @Test
    @DisplayName("만든 사람은 \"다른 사람도 고칠 수 있게\"를 카드로 켠다")
    void theCreatorTurnsParticipantEditingOnThroughACard() throws Exception {
        String job = teamUpdateTurn(alice, "토요일 러닝 다른 사람도 고칠 수 있게 해 줘", "\"participants_can_edit\":\"true\"");

        JsonNode update = onlyProposal(job, alice);
        assertThat(update.path("status").asText()).isEqualTo("PENDING");
        assertThat(participantsCanEdit(run)).isFalse();

        ResponseEntity<String> accepted = accept(update, alice);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(participantsCanEdit(run)).isTrue();
    }

    @Test
    @DisplayName("참여자는 \"참여자도 수정할 수 있어요\"가 켜졌으면 카드를 받고, 확인하면 바뀐다")
    void aParticipantChangesItWhenParticipantEditingIsOn() throws Exception {
        participantEditing(true);
        automatic(bob);

        String job = teamUpdateTurn(bob, "토요일 러닝 9시로 바꿔 줘", "\"new_time\":\"09:00\"");

        JsonNode update = onlyProposal(job, bob);
        assertThat(update.path("status").asText()).isEqualTo("PENDING");

        ResponseEntity<String> accepted = accept(update, bob);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(startHourOf(run)).isEqualTo(9);
    }

    @Test
    @DisplayName("참여자는 \"참여자도 수정할 수 있어요\"가 꺼졌으면 카드가 나오지 않는다")
    void aParticipantCannotChangeItWhenParticipantEditingIsOff() throws Exception {
        String job = teamUpdateTurn(bob, "토요일 러닝 9시로 바꿔 줘", "\"new_time\":\"09:00\"");

        assertNothingProposed(job, bob, "PARTICIPANT_EDITING_OFF");
    }

    @Test
    @DisplayName("참여하지 않은 멤버는 바꿀 수 없다")
    void aMemberWhoDoesNotTakePartCannotChangeIt() throws Exception {
        participantEditing(true);

        String job = teamUpdateTurn(carol, "토요일 러닝 9시로 바꿔 줘", "\"new_time\":\"09:00\"");

        assertNothingProposed(job, carol, "NOT_A_PARTICIPANT");
    }

    @Test
    @DisplayName("참여자도 참여자 편집은 바꾸지 못한다 — 만든 사람만이다")
    void onlyTheCreatorChangesParticipantEditing() throws Exception {
        participantEditing(true);

        String job = teamUpdateTurn(bob, "토요일 러닝 나만 고칠 수 있게 해 줘", "\"participants_can_edit\":\"false\"");

        assertNothingProposed(job, bob, "OWNER_ONLY");
        assertThat(participantsCanEdit(run)).isTrue();
    }

    @Test
    @DisplayName("모임 밖 사람은 그 일정을 가리킬 수도 없다")
    void someoneOutsideTheGroupCannotPointAtIt() throws Exception {
        UUID stranger = newUser();
        try {
            model.then(request -> calls(call("ask_team", "{\"task\":\"러닝크루 토요일 러닝 9시로\"}")))
                    .then(request -> calls(call("list_teams", "{}")))
                    .then(request -> calls(
                            call("propose_update", "{\"schedule\":\"s1\",\"new_time\":\"09:00\",\"confidence\":95}")))
                    .then(request -> {
                        toolResults.add(lastResult(request));
                        return AgentModelReply.answer("찾지 못했어요");
                    })
                    .then(request -> AgentModelReply.answer("찾지 못했어요."));
            String job = submit(stranger, "러닝크루 토요일 러닝 9시로");
            runInterpretationJob.run(UUID.fromString(job));

            assertThat(proposalsOf(job, stranger).size()).isZero();
            assertThat(toolResults.getLast().toString()).contains("NOT_FOUND");
            assertThat(startHourOf(run)).isEqualTo(7);
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", stranger);
        }
    }

    @Test
    @DisplayName("카드를 받은 뒤 만든 사람이 참여자 편집을 끄면 확인이 거절되고 아무것도 바뀌지 않는다")
    void confirmingAfterEditingWasTurnedOffChangesNothing() throws Exception {
        participantEditing(true);
        String job = teamUpdateTurn(bob, "토요일 러닝 9시로 바꿔 줘", "\"new_time\":\"09:00\"");
        JsonNode update = onlyProposal(job, bob);
        participantEditing(false);

        ResponseEntity<String> accepted = accept(update, bob);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(accepted.getBody()).contains("SCHEDULE_CHECK_ONLY");
        assertThat(startHourOf(run)).isEqualTo(7);
        assertThat(onlyProposal(job, bob).path("status").asText())
                .as("거절된 확인은 카드를 대기 그대로 둔다")
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("참여자 편집이 꺼져 있어도 참여자는 자기 알림을 카드로 바꾸고, 다른 사람의 알림과 일정의 알림은 그대로다")
    void aParticipantChangesOwnRemindersWhenParticipantEditingIsOff() throws Exception {
        answerJoin(carol, run);
        List<Integer> creatorBefore = scheduleReminders(run);
        List<Integer> carolBefore = memberReminders(run, carol);
        automatic(bob);

        String job = teamUpdateTurn(bob, "토요일 러닝 30분 전이랑 하루 전에 알려 줘", "\"reminders\":[\"30\",\"1440\"]");

        JsonNode update = onlyProposal(job, bob);
        assertThat(update.path("status").asText()).as("알림도 새 칸이라 묻는다").isEqualTo("PENDING");

        ResponseEntity<String> accepted = accept(update, bob);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(memberReminders(run, bob)).containsExactly(30, 1440);
        assertThat(memberReminders(run, carol)).as("다른 참여자의 알림").isEqualTo(carolBefore);
        assertThat(scheduleReminders(run)).as("일정(만든 사람)의 알림").isEqualTo(creatorBefore);
        assertThat(startHourOf(run)).isEqualTo(7);
        assertThat(participantsCanEdit(run)).isFalse();
    }

    @Test
    @DisplayName("참여자 편집이 꺼진 참여자가 알림과 시각을 함께 바꾸려 하면 카드가 나오지 않는다 — 알림만은 된다고 알린다")
    void aParticipantCannotMixRemindersWithOtherChangesWhenEditingIsOff() throws Exception {
        List<Integer> before = memberReminders(run, bob);

        String job = teamUpdateTurn(bob, "토요일 러닝 9시로 바꾸고 30분 전에 알려 줘", "\"new_time\":\"09:00\",\"reminders\":[\"30\"]");

        assertNothingProposed(job, bob, "ONLY_OWN_REMINDERS");
        assertThat(memberReminders(run, bob)).isEqualTo(before);
    }

    @Test
    @DisplayName("참여하지 않은 멤버는 알림도 바꾸지 못한다")
    void aMemberWhoDoesNotTakePartCannotChangeReminders() throws Exception {
        String job = teamUpdateTurn(carol, "토요일 러닝 30분 전에 알려 줘", "\"reminders\":[\"30\"]");

        assertNothingProposed(job, carol, "NOT_A_PARTICIPANT");
        assertThat(memberReminders(run, carol)).isEmpty();
    }

    @Test
    @DisplayName("만든 사람의 알림 바꾸기는 그대로 — 카드로 일정의 알림을 바꾸고 참여자의 알림은 그대로다")
    void theCreatorsReminderChangeIsUnchanged() throws Exception {
        List<Integer> bobBefore = memberReminders(run, bob);

        String job = teamUpdateTurn(alice, "토요일 러닝 하루 전에 알려 줘", "\"reminders\":[\"1440\"]");

        JsonNode update = onlyProposal(job, alice);
        assertThat(update.path("status").asText()).isEqualTo("PENDING");

        ResponseEntity<String> accepted = accept(update, alice);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(scheduleReminders(run)).containsExactly(1440);
        assertThat(memberReminders(run, bob)).isEqualTo(bobBefore);
    }

    @Test
    @DisplayName("알림 카드를 받은 뒤 참여를 그만두면 확인이 거절되고 아무것도 바뀌지 않는다")
    void confirmingOwnRemindersAfterLeavingChangesNothing() throws Exception {
        List<Integer> creatorBefore = scheduleReminders(run);
        String job = teamUpdateTurn(bob, "토요일 러닝 30분 전에 알려 줘", "\"reminders\":[\"30\"]");
        JsonNode update = onlyProposal(job, bob);
        leave(bob, run);

        ResponseEntity<String> accepted = accept(update, bob);

        assertThat(accepted.getStatusCode().is4xxClientError())
                .as(accepted.getBody())
                .isTrue();
        assertThat(memberReminders(run, bob)).isEmpty();
        assertThat(scheduleReminders(run)).isEqualTo(creatorBefore);
        assertThat(onlyProposal(job, bob).path("status").asText()).isEqualTo("PENDING");
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** 안내 → 모임 에이전트(모임 목록 → 모임 일정 → 첫 일정의 바꾸기, 확신 95) → 말 답. 바꾸기 도구의 결과는 {@link #toolResults}에 남는다. */
    private String teamUpdateTurn(UUID user, String said, String change) {
        model.then(request -> calls(call("ask_team", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(call("list_team_schedules", "{\"team\":\"" + firstRefIn(request) + "\"}")))
                .then(request -> calls(call(
                        "propose_update",
                        "{\"schedule\":\"" + firstRefIn(request) + "\"," + change + ",\"confidence\":95}")))
                .then(request -> {
                    toolResults.add(lastResult(request));
                    return AgentModelReply.answer("결과");
                })
                .then(request -> AgentModelReply.answer("결과를 알려 드려요."));
        String job = submit(user, said);
        runInterpretationJob.run(UUID.fromString(job));
        return job;
    }

    private void assertNothingProposed(String job, UUID user, String reason) {
        assertThat(proposalsOf(job, user).size()).isZero();
        assertThat(toolResults.getLast().path("not_proposed").asText()).isEqualTo(reason);
        assertThat(startHourOf(run)).isEqualTo(7);
    }

    private JsonNode onlyProposal(String job, UUID user) {
        JsonNode made = proposalsOf(job, user);
        assertThat(made.size()).as(made.toString()).isOne();
        assertThat(made.get(0).path("type").asText()).isEqualTo("UPDATE");
        return made.get(0);
    }

    private JsonNode proposalsOf(String job, UUID user) {
        try {
            return json.readTree(
                    get("/v1/interpretation-jobs/" + job + "/proposals", user).getBody());
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    private ResponseEntity<String> accept(JsonNode proposal, UUID user) {
        return post("/v1/schedule-proposals/" + proposal.path("id").asText() + "/accept", user, "{}");
    }

    private int startHourOf(String schedule) {
        OffsetDateTime start = jdbc.queryForObject(
                "SELECT start_at FROM schedules WHERE id = ?", OffsetDateTime.class, UUID.fromString(schedule));
        return start.atZoneSameInstant(SEOUL).getHour();
    }

    /** 일정 자신의 알림 — 만든 사람의 것이다. */
    private List<Integer> scheduleReminders(String schedule) {
        return jdbc.queryForList(
                "SELECT minutes_before FROM schedule_reminders WHERE schedule_id = ? ORDER BY minutes_before",
                Integer.class,
                UUID.fromString(schedule));
    }

    /** 함께하는 사람 각자의 알림. */
    private List<Integer> memberReminders(String schedule, UUID user) {
        return jdbc.queryForList(
                "SELECT minutes_before FROM schedule_member_reminders WHERE schedule_id = ? AND user_id = ?"
                        + " ORDER BY minutes_before",
                Integer.class,
                UUID.fromString(schedule),
                user);
    }

    private boolean participantsCanEdit(String schedule) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT participants_can_edit FROM team_schedules WHERE schedule_id = ?",
                Boolean.class,
                UUID.fromString(schedule)));
    }

    /** 앱의 모임 일정 칸 바꾸기 — 만든 사람이 한다. */
    private void participantEditing(boolean on) {
        HttpHeaders headers = bearer(alice);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> changed = http.exchange(
                "/v1/schedules/" + run + "/team/participants-can-edit",
                HttpMethod.PUT,
                new HttpEntity<>("{\"participantsCanEdit\":" + on + "}", headers),
                String.class);
        assertThat(changed.getStatusCode().is2xxSuccessful())
                .as(changed.getBody())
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

    private UUID createTeam(UUID owner, String name) {
        ResponseEntity<String> created = post("/v1/teams", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        UUID id = UUID.fromString(idIn(created.getBody()));
        teams.add(id);
        return id;
    }

    private void addMember(UUID teamId, UUID user) {
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES (?, ?, 'MEMBER', now(), 1)",
                teamId,
                user);
    }

    private String createTeamSchedule(UUID owner, UUID teamId, String title) {
        LocalDate day = LocalDate.now(SEOUL).plusDays(3);
        ResponseEntity<String> created = post(
                "/v1/teams/" + teamId + "/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\""
                        + day.atTime(7, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"endAt\":\"" + day.atTime(8, 0).atZone(SEOUL).toOffsetDateTime()
                        + "\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryType\":\"PLAIN\","
                        + "\"reminderMinutesBeforeList\":[60]}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return idIn(created.getBody());
    }

    /** 앱의 일정 삭제 — 참여자에게는 나가기다. */
    private void leave(UUID user, String schedule) {
        ResponseEntity<String> left = http.exchange(
                "/v1/schedules/" + schedule, HttpMethod.DELETE, new HttpEntity<>(bearer(user)), String.class);
        assertThat(left.getStatusCode().is2xxSuccessful()).as(left.getBody()).isTrue();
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
        return lastResult(request).path("items").get(0).path("ref").asText();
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
