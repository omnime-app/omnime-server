package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: 지운 일정은 어디에도 새지 않고, 되살리면 같은 id로 딸린 것까지 돌아온다 — 실제 HTTP·Postgres·조립으로 본다.
 *
 * <p>앨리스가 밥과 함께하는 개인 일정(공유 링크·기기 짝)과 밥이 멤버인 모임의 일정을 만들고 앱에서 지운다. 앨리스의 목록·기간·회차·
 * 검색·상세·공유 목록·기기 짝, 밥의 기간·회차·검색·상세·받은 공유·모임 일정·초대 링크, Omni의 읽기 도구 어디에도 없어야 한다. Omni의
 * 지운 일정 도구는 앨리스에게만 그것을 보이고, 되살리기 카드를 누르면 같은 id로 돌아와 밥에게도 다시 보인다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class ScheduleSoftDeleteE2ETest {
    private static final String MARK = "SOFTDEL-7c1e";
    private static final String RANGE = "from=2026-10-31T15:00:00Z&to=2026-11-30T15:00:00Z";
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
    private ToolGate agentToolGate;

    @Autowired
    private ConversationRefs conversationRefs;

    @Autowired
    private ConversationStore conversationStore;

    @Autowired
    private AdvanceTeamLifecycle teamLifecycle;

    @Autowired
    private DeletedSchedules deletedSchedules;

    private final ObjectMapper json = new ObjectMapper();
    private UUID alice;
    private UUID bob;
    private UUID team;

    @BeforeEach
    void setUp() {
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        if (team != null) {
            TeamCleanup.delete(jdbc, "id = ?", team);
        }
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("지운 개인·모임 일정은 주인·함께하는 사람·모임 멤버·Omni 어디에도 없고, 되살리면 같은 id로 딸린 것까지 돌아온다")
    void aDeletedScheduleLeaksNowhereAndComesBackWhole() throws Exception {
        UUID personal = idOf(post(
                "/v1/schedules",
                alice,
                "{\"title\":\"" + MARK + " 개인\",\"startAt\":\"2026-11-04T10:00:00+09:00\","
                        + "\"endAt\":\"2026-11-04T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\","
                        + "\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"EK-SOFTDEL\"}"));
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', NOW())",
                personal,
                bob);
        String token = shareLink(personal);
        team = idOf(post("/v1/teams", alice, "{\"name\":\"지움모임\",\"color\":\"#FF8A00\"}"));
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation)"
                        + " VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                bob);
        UUID teamSchedule = idOf(post(
                "/v1/teams/" + team + "/schedules",
                alice,
                "{\"title\":\"" + MARK + " 모임\",\"startAt\":\"2026-11-07T07:00:00+09:00\","
                        + "\"endAt\":\"2026-11-07T08:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\","
                        + "\"categoryType\":\"PLAIN\",\"audience\":\"ALL\"}"));
        UUID conversation =
                conversationStore.start(alice, AgentChannel.APP, Instant.now()).id();
        String leakedRef = conversationRefs.register(conversation, alice, AssistantKinds.SCHEDULE, personal);

        // 지우기 전에는 다 보인다 — 아래의 "없다"가 시험의 헛돎이 아니다.
        assertThat(everythingAliceSees(personal)).contains(MARK + " 개인", MARK + " 모임", "EK-SOFTDEL");
        assertThat(everythingBobSees(personal, teamSchedule)).contains(MARK + " 개인", MARK + " 모임");
        assertThat(agentReads(alice, conversation, leakedRef)).contains(MARK);

        assertThat(delete("/v1/schedules/" + personal, alice).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(delete("/v1/schedules/" + teamSchedule, alice).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(everythingAliceSees(personal)).doesNotContain(MARK).doesNotContain("EK-SOFTDEL");
        assertThat(everythingBobSees(personal, teamSchedule)).doesNotContain(MARK);
        assertThat(get("/v1/schedules/" + personal, alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/schedules/" + personal, bob).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/schedules/" + teamSchedule, bob).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/v1/share-links/resolve", bob, "{\"token\":\"" + token + "\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(agentReads(alice, conversation, leakedRef)).doesNotContain(MARK);
        assertThat(call(
                                alice,
                                conversation,
                                AssistantAgents.SCHEDULE,
                                "get_schedule",
                                "{\"schedule\":\"" + leakedRef + "\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.NOT_FOUND);
        UUID bobsConversation =
                conversationStore.start(bob, AgentChannel.APP, Instant.now()).id();
        assertThat(agentReads(bob, bobsConversation, null)).doesNotContain(MARK);
        assertThat(call(bob, bobsConversation, AssistantAgents.SCHEDULE, "list_deleted_schedules", "{}")
                        .content())
                .as("함께하던 사람에게 지운 일정은 보이지 않는다")
                .doesNotContain(MARK);
        String leakedToBob =
                conversationRefs.register(bobsConversation, bob, AssistantKinds.DELETED_SCHEDULE, personal);
        assertThat(call(
                                bob,
                                bobsConversation,
                                AssistantAgents.SCHEDULE,
                                "propose_restore",
                                "{\"schedule\":\"" + leakedToBob + "\"}")
                        .outcome())
                .as("새어 든 참조로도 남의 지운 일정은 되살리지 못한다")
                .isEqualTo(ToolCallOutcome.NOT_FOUND);
        // 딸린 것은 그대로 남는다. 기기 짝만 풀린다 — 기기는 사본을 지우고, 되살리면 다시 내보낸다.
        assertThat(count("SELECT COUNT(*) FROM schedule_members WHERE schedule_id = ?", personal))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM schedule_share_links WHERE schedule_id = ?", personal))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM calendar_event_links WHERE schedule_id = ?", personal))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_via || ':' || (deleted_by = ?) FROM schedules WHERE id = ?",
                        String.class,
                        alice,
                        personal))
                .isEqualTo("APP:true");

        ToolResult deleted = call(
                alice,
                conversation,
                AssistantAgents.SCHEDULE,
                "list_deleted_schedules",
                "{\"query\":\"" + MARK + "\"}");
        assertThat(deleted.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(deleted.content()).contains(MARK + " 개인", MARK + " 모임", "deleted_schedule");
        for (UUID gone : new UUID[] {personal, teamSchedule}) {
            String ref = conversationRefs.register(conversation, alice, AssistantKinds.DELETED_SCHEDULE, gone);
            ToolResult offered = call(
                    alice, conversation, AssistantAgents.SCHEDULE, "propose_restore", "{\"schedule\":\"" + ref + "\"}");
            assertThat(offered.outcome()).as(offered.content()).isEqualTo(ToolCallOutcome.OK);
        }
        for (UUID card : jdbc.queryForList(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'restore_cancelled'",
                UUID.class,
                alice)) {
            ResponseEntity<String> restored = post("/v1/ai-actions/" + card + "/confirm", alice, "");
            assertThat(restored.getStatusCode()).as(restored.getBody()).isEqualTo(HttpStatus.OK);
        }

        assertThat(get("/v1/schedules/" + personal, bob).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(everythingBobSees(personal, teamSchedule)).contains(MARK + " 개인", MARK + " 모임");
        assertThat(everythingAliceSees(personal)).contains(MARK + " 개인", MARK + " 모임");
        assertThat(post("/v1/share-links/resolve", bob, "{\"token\":\"" + token + "\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(count(
                        "SELECT COUNT(*) FROM schedules WHERE id IN (?, ?) AND deleted_at IS NULL",
                        personal,
                        teamSchedule))
                .isEqualTo(2);
        assertThat(call(alice, conversation, AssistantAgents.SCHEDULE, "list_deleted_schedules", "{}")
                        .content())
                .doesNotContain(MARK);
    }

    /**
     * 모임을 완전히 지워도 모임 일정은 지움 표시로 남는다 — 모임 칸이 비어 개인 일정처럼 보일 수 있는 행이라 주인·멤버·Omni 어디에도
     * 없고, 되살리는 길도 없다(지운 일정 목록·되살리기 카드). 그 전에 앱에서 지운 일정도 모임 id를 남기고 되살아나지 않는다.
     */
    @Test
    @DisplayName("모임을 완전히 지우면 모임 일정은 지움 표시로 남고 어디에도 보이지 않으며 되살아나지 않는다")
    void aPurgedTeamsSchedulesStayAsDeletedRowsThatNeverComeBack() throws Exception {
        team = idOf(post("/v1/teams", alice, "{\"name\":\"없앨모임\",\"color\":\"#FF8A00\"}"));
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation)"
                        + " VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                bob);
        UUID past = teamSchedule(MARK + " 지난 모임", "2026-10-01T07:00:00+09:00");
        UUID removedEarlier = teamSchedule(MARK + " 먼저 지운 모임", "2026-10-02T07:00:00+09:00");
        String window = "from=2026-09-29T15:00:00Z&to=2026-10-03T15:00:00Z";
        assertThat(ok(get("/v1/teams/" + team + "/schedules?scope=PAST", bob))).contains(MARK + " 지난 모임");
        assertThat(get("/v1/schedules/" + past, bob).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(delete("/v1/schedules/" + removedEarlier, alice).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(delete("/v1/teams/" + team, alice).getStatusCode()).isEqualTo(HttpStatus.OK);
        jdbc.update("UPDATE teams SET delete_requested_at = now() - INTERVAL '7 days 1 minute' WHERE id = ?", team);
        teamLifecycle.purgeDue(1000);

        assertThat(count("SELECT COUNT(*) FROM teams WHERE id = ? AND deleted_at IS NOT NULL", team))
                .as("모임은 지움 표시로 남는다(재설계 PR-D)")
                .isOne();
        assertThat(jdbc.queryForList(
                        "SELECT s.deleted_via FROM schedules s JOIN team_schedules t ON t.schedule_id = s.id"
                                + " WHERE s.id IN (?, ?) AND t.team_id = ? ORDER BY s.start_at",
                        String.class,
                        past,
                        removedEarlier,
                        team))
                .as("행은 남고 모임 곁 줄이 그 모임을 계속 가리킨다")
                .containsExactly("TEAM_DELETED", "APP");
        for (UUID viewer : new UUID[] {alice, bob}) {
            assertThat(ok(get("/v1/schedules/range?" + window, viewer))).doesNotContain(MARK);
            assertThat(ok(get("/v1/schedules/occurrences?" + window, viewer))).doesNotContain(MARK);
            assertThat(ok(get("/v1/schedules/search?q=" + MARK + "&period=ALL", viewer)))
                    .doesNotContain(MARK);
            assertThat(get("/v1/schedules/" + past, viewer).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        UUID conversation =
                conversationStore.start(alice, AgentChannel.APP, Instant.now()).id();
        assertThat(agentReads(alice, conversation, null)).doesNotContain(MARK);
        assertThat(call(alice, conversation, AssistantAgents.SCHEDULE, "list_deleted_schedules", "{}")
                        .content())
                .as("지운 일정 목록에도 없다")
                .doesNotContain(MARK);
        for (UUID gone : new UUID[] {past, removedEarlier}) {
            String ref = conversationRefs.register(conversation, alice, AssistantKinds.DELETED_SCHEDULE, gone);
            assertThat(call(
                                    alice,
                                    conversation,
                                    AssistantAgents.SCHEDULE,
                                    "propose_restore",
                                    "{\"schedule\":\"" + ref + "\"}")
                            .outcome())
                    .isEqualTo(ToolCallOutcome.NOT_FOUND);
            assertThat(deletedSchedules.restore(alice, gone))
                    .as("제안 되돌리기가 쓰는 되살리기도 받지 않는다")
                    .isEqualTo(RestoreOutcome.NOT_FOUND);
        }
        team = null;
    }

    /**
     * 모임을 떠나면 지운 모임 일정에서도 떼어진다 — 되살려도 떠난 사람에게 보이지 않는다. 주인이 모임을 떠났거나 모임이 끝난 모임 일정은
     * 되살리지 않는다(지운 일정 목록에서 빠지고, 카드는 까닭을 말하고, 되살리기는 TEAM_UNAVAILABLE).
     */
    @Test
    @DisplayName("모임을 떠나면 지운 모임 일정에서도 떼어지고, 돌아갈 모임이 없는 모임 일정은 되살리지 않는다")
    void leavingATeamDetachesFromDeletedSchedulesAndBlocksRestoresWithoutATeam() throws Exception {
        team = idOf(post("/v1/teams", alice, "{\"name\":\"떠날모임\",\"color\":\"#FF8A00\"}"));
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation)"
                        + " VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                bob);
        UUID alicesMeeting = teamSchedule(alice, MARK + " 앨리스 모임", "2026-11-07T07:00:00+09:00");
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', NOW())"
                        + " ON CONFLICT DO NOTHING",
                alicesMeeting,
                bob);
        UUID bobsMeeting = teamSchedule(bob, MARK + " 밥 모임", "2026-11-08T07:00:00+09:00");
        assertThat(delete("/v1/schedules/" + alicesMeeting, alice).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(delete("/v1/schedules/" + bobsMeeting, bob).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> left = post("/v1/teams/" + team + "/leave", bob, "{}");
        assertThat(left.getStatusCode().is2xxSuccessful()).as(left.getBody()).isTrue();

        assertThat(count(
                        "SELECT COUNT(*) FROM schedule_members WHERE schedule_id = ? AND user_id = ?",
                        alicesMeeting,
                        bob))
                .as("지운 일정의 멤버 줄도 지운다")
                .isZero();
        assertThat(deletedSchedules.restore(alice, alicesMeeting)).isEqualTo(RestoreOutcome.RESTORED);
        assertThat(get("/v1/schedules/" + alicesMeeting, bob).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ok(get("/v1/schedules/range?" + RANGE, bob))).doesNotContain(MARK);
        assertThat(ok(get("/v1/me/sharing?side=RECEIVED", bob))).doesNotContain(alicesMeeting.toString());

        UUID conversation =
                conversationStore.start(bob, AgentChannel.APP, Instant.now()).id();
        assertThat(call(bob, conversation, AssistantAgents.SCHEDULE, "list_deleted_schedules", "{}")
                        .content())
                .as("주인이 떠난 모임의 일정은 지운 일정 목록에 없다")
                .doesNotContain(MARK);
        String ref = conversationRefs.register(conversation, bob, AssistantKinds.DELETED_SCHEDULE, bobsMeeting);
        assertThat(call(
                                bob,
                                conversation,
                                AssistantAgents.SCHEDULE,
                                "propose_restore",
                                "{\"schedule\":\"" + ref + "\"}")
                        .content())
                .contains("TEAM_SCHEDULE_NOT_RESTORABLE");
        assertThat(deletedSchedules.restore(bob, bobsMeeting)).isEqualTo(RestoreOutcome.TEAM_UNAVAILABLE);

        UUID ended = teamSchedule(alice, MARK + " 끝난 모임", "2026-11-09T07:00:00+09:00");
        assertThat(delete("/v1/schedules/" + ended, alice).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        jdbc.update("UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?", team);
        assertThat(deletedSchedules.restore(alice, ended)).isEqualTo(RestoreOutcome.TEAM_UNAVAILABLE);
        assertThat(count("SELECT COUNT(*) FROM schedules WHERE id = ? AND deleted_at IS NOT NULL", ended))
                .isEqualTo(1);
    }

    private UUID teamSchedule(String title, String startAt) {
        return teamSchedule(alice, title, startAt);
    }

    private UUID teamSchedule(UUID by, String title, String startAt) {
        return idOf(post(
                "/v1/teams/" + team + "/schedules",
                by,
                "{\"title\":\"" + title + "\",\"startAt\":\"" + startAt + "\","
                        + "\"endAt\":\"" + startAt.replace("07:00", "08:00") + "\",\"allDay\":false,"
                        + "\"timezone\":\"Asia/Seoul\",\"categoryType\":\"PLAIN\",\"audience\":\"ALL\"}"));
    }

    /** 앨리스가 앱에서 보는 곳 전부를 한 글로. 일정 id만 싣는 곳(공유 목록)은 id가 실리면 표식을 둔다. */
    private String everythingAliceSees(UUID personal) {
        String sharing = ok(get("/v1/me/sharing?side=OWNED", alice));
        return String.join(
                "\n",
                ok(get("/v1/schedules?from=2026-10-31T15:00:00Z", alice)),
                ok(get("/v1/schedules/range?" + RANGE, alice)),
                ok(get("/v1/schedules/occurrences?" + RANGE, alice)),
                ok(get("/v1/schedules/search?q=" + MARK + "&period=ALL", alice)),
                ok(get("/v1/teams/" + team + "/schedules", alice)),
                sharing.contains(personal.toString()) ? MARK + " 개인(내 공유)" : "",
                ok(get("/v1/calendar-sync/apple_local/pairs", alice)));
    }

    private String everythingBobSees(UUID personal, UUID teamSchedule) {
        String sharing = ok(get("/v1/me/sharing?side=RECEIVED", bob));
        String requests = ok(get("/v1/me/team-requests", bob));
        return String.join(
                "\n",
                ok(get("/v1/schedules/range?" + RANGE, bob)),
                ok(get("/v1/schedules/occurrences?" + RANGE, bob)),
                ok(get("/v1/schedules/search?q=" + MARK + "&period=ALL", bob)),
                ok(get("/v1/teams/" + team + "/schedules", bob)),
                sharing.contains(personal.toString()) ? MARK + " 개인(받은 공유)" : "",
                requests.contains(teamSchedule.toString()) ? MARK + " 모임(답할 요청)" : "");
    }

    /** Omni의 일정 읽기 도구(목록·찾기, 새어 든 참조의 상세)가 돌려준 글. */
    private String agentReads(UUID user, UUID conversation, String ref) throws Exception {
        StringBuilder read = new StringBuilder();
        read.append(call(
                        user,
                        conversation,
                        AssistantAgents.SCHEDULE,
                        "list_schedules",
                        "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}")
                .content());
        read.append(call(
                        user,
                        conversation,
                        AssistantAgents.SCHEDULE,
                        "search_schedules",
                        "{\"query\":\"" + MARK + "\",\"period\":\"all\"}")
                .content());
        if (ref != null) {
            read.append(
                    call(user, conversation, AssistantAgents.SCHEDULE, "get_schedule", "{\"schedule\":\"" + ref + "\"}")
                            .content());
        }
        return read.toString();
    }

    private ToolResult call(UUID user, UUID conversation, AgentDefinition agent, String tool, String arguments)
            throws Exception {
        ToolContext context = ToolContext.root(AgentPrincipal.of(user, AgentChannel.APP), conversation, agent.key());
        return agentToolGate.call(
                agent, context, new ToolCall(UUID.randomUUID().toString(), tool, json.readTree(arguments)));
    }

    private String shareLink(UUID scheduleId) throws Exception {
        ResponseEntity<String> created =
                post("/v1/schedules/" + scheduleId + "/share-links", alice, "{\"role\":\"VIEWER\"}");
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        String url = json.readTree(created.getBody()).get("url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private static String ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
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

    private ResponseEntity<String> get(String path, UUID user) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(user)), String.class);
    }

    private ResponseEntity<String> delete(String path, UUID user) {
        return http.exchange(path, HttpMethod.DELETE, new HttpEntity<>(bearer(user)), String.class);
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
