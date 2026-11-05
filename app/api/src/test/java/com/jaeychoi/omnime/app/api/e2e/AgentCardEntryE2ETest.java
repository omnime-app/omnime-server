package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;

/**
 * 모든 확인 카드는 화면의 입구다(기획 2026-10-31 3절, 서버 S) — 카드의 보이는 칸에 본문 누르기({@code open})와 [수정하기]({@code edit})가 근무
 * 카드와 같은 꼴로 실린다. 화면 이름은 앱의 것 그대로이고, id는 그 사람이 앱에서 볼 수 있는 것만이다. 도구는 실제 관문으로 부르고 카드는 앱이
 * 받는 응답({@code GET /v1/ai-actions})으로 읽는다. 모델은 부르지 않는다.
 */
@Import(AgentE2EConfig.class)
class AgentCardEntryE2ETest extends BlockBoundaryE2ESupport {

    @Autowired
    private ToolGate agentToolGate;

    @Autowired
    private ConversationRefs conversationRefs;

    @Autowired
    private ConversationStore conversationStore;

    private final Map<UUID, UUID> conversations = new HashMap<>();

    /**
     * 차단한 사이인 멤버는 카드로 고를 수 없고 그 id는 어느 카드에도 실리지 않는다 — 앱의 멤버 고르기에서 빠지는 것과 같다. 일정 조율 카드의 보이는 칸은
     * 이름뿐이고 받을 멤버 id는 [수정하기]의 채울 값에만 있다.
     */
    @Test
    void cardsCarryOnlyIdsTheViewerMaySee() throws Exception {
        UUID leader = person("모임장");
        UUID member = person("멤버");
        UUID blocked = person("차단됨");
        UUID another = person("다른멤버");
        JsonNode created = team(leader, "가림팀");
        String team = idOf(created);
        joined(member, created);
        joined(another, created);
        joined(blocked, created);
        block(leader, blocked);
        String t = ref(leader, AssistantKinds.TEAM, team);

        JsonNode selected =
                card(leader, AssistantAgents.TEAM, "propose_time_poll", pollAsk(t, "[\"" + nicknameOf(member) + "\"]"));
        assertThat(selected.path("open").toString()).isEqualTo(screen("team_detail", "teamId", team));
        assertThat(selected.at("/edit/screen").asText()).isEqualTo("time_poll_create");
        assertThat(selected.at("/edit/teamId").asText()).isEqualTo(team);
        assertThat(selected.at("/edit/prefill/audience").asText()).isEqualTo("SELECTED");
        assertThat(selected.at("/edit/prefill/targetUserIds").toString()).isEqualTo("[\"" + member + "\"]");
        assertThat(selected.at("/edit/prefill/title").asText()).isEqualTo("회식");
        assertThat(selected.at("/edit/prefill/windowStart").asText()).isEqualTo("18:00");
        assertThat(selected.at("/edit/prefill").has("team")).isFalse();
        ObjectNode outside = selected.deepCopy();
        outside.remove("edit");
        assertThat(outside.toString()).as("보이는 칸에는 이름만").doesNotContain(member.toString());
        assertThat(outside.path("people").toString()).contains(nicknameOf(member));

        JsonNode everyone = card(leader, AssistantAgents.TEAM, "propose_time_poll", pollAsk(t, "[]"));
        assertThat(everyone.at("/edit/prefill/audience").asText()).isEqualTo("ALL");
        assertThat(everyone.at("/edit/prefill/targetUserIds").toString()).isEqualTo("[]");

        for (JsonNode shown : new JsonNode[] {selected, everyone}) {
            assertThat(shown.toString()).doesNotContain(blocked.toString());
        }
    }

    /** 조율 카드는 모임 id를 함께 싣는다 — 답은 답하기 화면에 내 답을 칠해 두고, 관리는 관리 화면, 정하기만 정할 때를 채운다. */
    @Test
    void pollCardsCarryTheirGroupAndPrefillTheAnswerAndTheDecision() throws Exception {
        UUID leader = person("모임장");
        UUID member = person("멤버");
        JsonNode created = team(leader, "조율팀");
        String team = idOf(created);
        joined(member, created);
        String poll = poll(leader, team, "회식").path("id").asText();
        ObjectNode manage = (ObjectNode) json.readTree(screen("time_poll_manage", "teamId", team, "pollId", poll));

        JsonNode answer = card(
                member,
                AssistantAgents.TEAM,
                "propose_poll_answer",
                "{\"poll\":\"" + ref(member, AssistantKinds.POLL, poll) + "\",\"none\":true}");
        assertThat(answer.path("teamId").asText()).isEqualTo(team);
        assertThat(answer.path("open").toString())
                .isEqualTo(screen("time_poll_answer", "teamId", team, "pollId", poll));
        assertThat(answer.at("/edit/screen").asText()).isEqualTo("time_poll_answer");
        assertThat(answer.at("/edit/pollId").asText()).isEqualTo(poll);
        assertThat(answer.at("/edit/prefill/answer").toString()).isEqualTo("{\"none\":true}");

        String v = ref(leader, AssistantKinds.POLL, poll);
        JsonNode close = card(
                leader, AssistantAgents.TEAM, "propose_poll_action", "{\"poll\":\"" + v + "\",\"action\":\"CLOSE\"}");
        assertThat(close.path("teamId").asText()).isEqualTo(team);
        assertThat(close.path("open")).isEqualTo(manage);
        assertThat(close.path("edit").isNull()).isTrue();

        assertThat(post("/v1/time-polls/" + poll + "/close", as(leader), "{}")
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        JsonNode decide = card(
                leader,
                AssistantAgents.TEAM,
                "propose_poll_action",
                "{\"poll\":\"" + v + "\",\"action\":\"DECIDE\",\"start\":\"" + pollDay() + "T18:00\"}");
        assertThat(decide.path("open")).isEqualTo(manage);
        assertThat(decide.at("/edit/screen").asText()).isEqualTo("time_poll_manage");
        assertThat(decide.at("/edit/pollId").asText()).isEqualTo(poll);
        assertThat(OffsetDateTime.parse(decide.at("/edit/prefill/startAt").asText())
                        .toInstant())
                .isEqualTo(pollDay().atTime(18, 0).atZone(SEOUL).toInstant());
    }

    /** 모임 일정의 참여 신청과 그 답 — 그 일정 상세로, 신청 답은 신청한 사람을 짚는다. */
    @Test
    void groupScheduleCardsOpenTheScheduleAndPointAtTheApplicant() throws Exception {
        UUID leader = person("모임장");
        UUID member = person("멤버");
        UUID asked = person("요청받은멤버");
        JsonNode created = team(leader, "신청팀");
        String team = idOf(created);
        joined(member, created);
        joined(asked, created);
        String schedule = teamSchedule(
                leader,
                team,
                "러닝",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + asked + "\"], \"applyOpen\": true");

        JsonNode apply = card(
                member,
                AssistantAgents.TEAM,
                "propose_team_apply",
                "{\"schedule\":\"" + ref(member, AssistantKinds.SCHEDULE, schedule) + "\"}");
        assertThat(apply.path("open").toString()).isEqualTo(screen("schedule_detail", "scheduleId", schedule));
        assertThat(apply.path("edit").isNull()).isTrue();

        apply(member, schedule);
        JsonNode decision = card(
                leader,
                AssistantAgents.TEAM,
                "propose_application_decision",
                "{\"schedule\":\"" + ref(leader, AssistantKinds.SCHEDULE, schedule) + "\",\"name\":\""
                        + nicknameOf(member) + "\",\"decision\":\"ACCEPT\"}");
        assertThat(decision.path("open").toString())
                .isEqualTo(screen("schedule_detail", "scheduleId", schedule, "userId", member.toString()));
        assertThat(decision.path("edit").isNull()).isTrue();
    }

    /** 완료·되살리기 카드 — 완료는 그 일정 상세로, 지운 일정은 열 화면이 없다(Q2①). */
    @Test
    void scheduleCardsOpenTheSchedule() throws Exception {
        UUID owner = person("주인");
        String todo = json.readTree(
                        post("/v1/categories", as(owner), "{\"name\":\"할일\",\"color\":\"#FF8A00\",\"type\":\"TODO\"}")
                                .getBody())
                .path("id")
                .asText();
        String report = personalSchedule(owner, "보고서", inDays(2), ", \"categoryId\": \"" + todo + "\"");
        String day = inDays(2).atZoneSameInstant(SEOUL).toLocalDate().toString();
        JsonNode complete = card(
                owner,
                AssistantAgents.SCHEDULE,
                "propose_complete",
                "{\"schedule\":\"" + ref(owner, AssistantKinds.SCHEDULE, report) + "\",\"date\":\"" + day + "\"}");
        assertThat(complete.path("open").toString())
                .isEqualTo(screen("schedule_detail", "scheduleId", report, "date", day));
        assertThat(complete.path("edit").isNull()).isTrue();

        String gone = personalSchedule(owner, "지운 일정");
        assertThat(delete("/v1/schedules/" + gone, as(owner)).getStatusCode().is2xxSuccessful())
                .isTrue();
        JsonNode restore = card(
                owner,
                AssistantAgents.SCHEDULE,
                "propose_restore",
                "{\"schedule\":\"" + ref(owner, AssistantKinds.DELETED_SCHEDULE, gone) + "\"}");
        assertThat(restore.has("open")).isTrue();
        assertThat(restore.path("open").isNull()).isTrue();
        assertThat(restore.path("edit").isNull()).isTrue();
    }

    // ---- 돕는 것

    private String pollAsk(String team, String with) {
        return "{\"team\":\"" + team + "\",\"title\":\"회식\",\"dates\":[\"" + pollDay()
                + "\"],\"window_start\":\"18:00\",\"window_end\":\"22:00\",\"with\":" + with + "}";
    }

    private void acceptRequestOf(UUID leader, String team, UUID who) throws Exception {
        for (JsonNode request : read(leader, "/v1/teams/" + team + "/join-requests")) {
            if (request.path("userId").asText().equals(who.toString())) {
                ResponseEntity<String> accepted = post(
                        "/v1/teams/" + team + "/join-requests/"
                                + request.path("requestId").asText() + "/accept",
                        as(leader),
                        "");
                assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.NO_CONTENT);
                return;
            }
        }
        throw new AssertionError("no join request from " + who);
    }

    /** 화면 하나 — 이름과 그 화면을 여는 id를 차례대로. 앱이 받는 꼴 그대로 견준다. */
    private String screen(String name, String... ids) {
        ObjectNode screen = json.createObjectNode().put("screen", name);
        for (int i = 0; i < ids.length; i += 2) {
            screen.put(ids[i], ids[i + 1]);
        }
        return screen.toString();
    }

    /** 그 사람의 대화에 그 사람이 볼 수 있는 것의 참조를 남긴다 — 목록 도구가 하는 일이다. */
    private String ref(UUID user, EntityKind kind, String id) {
        return conversationRefs.register(conversationOf(user), user, kind, UUID.fromString(id));
    }

    private UUID conversationOf(UUID user) {
        return conversations.computeIfAbsent(user, who -> conversationStore
                .start(who, AgentChannel.APP, Instant.now())
                .id());
    }

    private ToolResult call(UUID user, AgentDefinition agent, String tool, String arguments) throws Exception {
        ToolContext context =
                ToolContext.root(AgentPrincipal.of(user, AgentChannel.APP), conversationOf(user), agent.key());
        return agentToolGate.call(
                agent, context, new ToolCall(UUID.randomUUID().toString(), tool, json.readTree(arguments)));
    }

    /** 도구를 불러 카드를 남기고, 앱이 받는 그 카드의 보이는 칸을 돌려준다. */
    private JsonNode card(UUID user, AgentDefinition agent, String tool, String arguments) throws Exception {
        ToolResult result = call(user, agent, tool, arguments);
        assertThat(result.outcome()).as(tool + " " + result.content()).isEqualTo(ToolCallOutcome.OK);
        assertThat(result.content()).as(tool).contains("waiting_for");
        JsonNode pending = read(user, "/v1/ai-actions");
        JsonNode newest = null;
        for (JsonNode action : pending) {
            if (newest == null
                    || action.path("createdAt")
                                    .asText()
                                    .compareTo(newest.path("createdAt").asText())
                            >= 0) {
                newest = action;
            }
        }
        assertThat(newest).as(tool + " left no card").isNotNull();
        return newest.path("details");
    }
}
