package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;

/**
 * 남의 글을 읽은 턴(TurnTaint)의 카드 없는 쓰기는 거절이 아니라 카드다 — 실제 도구·관문·카드에 모델만 대역이다. "토요일 모임 일정 보고 메모해 줘"는 모임
 * 일정(남의 글)을 읽으니 메모 쓰기·고치기·모임 일정 숨기기가 모두 확인 카드가 되고, 누르기 전에는 아무것도 바뀌지 않으며, 누르면 그대로 된다.
 */
@Import(AgentE2EConfig.class)
class AgentOthersTextE2ETest extends BlockBoundaryE2ESupport {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");

    @Autowired
    private ReplayingAgentModel model;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    // ---- 카드 없는 쓰기 → 카드 ----

    @Test
    void cardlessWritesInATurnThatReadAGroupScheduleBecomeCardsThatWriteOnConfirm() throws Exception {
        UUID leader = person("모임장");
        UUID bob = person("밥");
        UUID carol = person("캐럴");
        JsonNode team = team(leader, "토요 러닝");
        joined(bob, team);
        joined(carol, team);
        String running = teamSchedule(
                leader,
                idOf(team),
                "토요일 러닝 7시",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + carol + "\"], \"applyOpen\": true");
        String groceries = memo(bob, "장보기");

        model.then(request -> calls(call("ask_team", "{\"task\":\"토요일 모임 일정 보고 메모해 줘\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(call("list_team_schedules", "{\"team\":\"t1\"}")))
                .then(request -> calls(call(
                        "set_team_schedule_hidden", "{\"schedule\":\"" + firstRefIn(request) + "\",\"hidden\":true}")))
                .then(request -> AgentModelReply.answer("숨기기 카드"))
                .then(request -> calls(call("ask_schedule", "{\"task\":\"토요일 러닝 메모해 줘\"}")))
                .then(request -> calls(call("list_memos", "{}")))
                .then(request -> calls(
                        call("write_memo", "{\"text\":\"토요일 러닝 7시\"}"),
                        call("edit_memo", "{\"memo\":\"" + memoRefIn(request, "장보기") + "\",\"text\":\"장보기 우유\"}")))
                .then(request -> AgentModelReply.answer("메모 카드"))
                .then(request -> AgentModelReply.answer("아래 카드에서 확인해 주세요."));
        runInterpretationJob.run(UUID.fromString(submit(bob, "토요일 모임 일정 보고 메모해 줘")));

        List<AgentModelRequest> requests = model.requests();
        String hideResult = requests.get(4).messages().getLast().text();
        List<AgentMessage> memoMessages = requests.get(8).messages();
        String writeResult = memoMessages.get(memoMessages.size() - 2).text();
        String editResult = memoMessages.getLast().text();
        for (String result : List.of(hideResult, writeResult, editResult)) {
            assertThat(result)
                    .as(result)
                    .contains("\"asked_first\":\"" + AutoApply.READ_OTHERS_TEXT + "\"")
                    .contains("\"waiting_for\"");
        }
        assertThat(memoTexts(bob)).as("누르기 전에는 메모가 그대로다").containsExactly("장보기");
        assertThat(dismissals(running, bob)).as("누르기 전에는 숨기지 않는다").isZero();
        assertThat(pendingKinds(bob)).containsExactlyInAnyOrder("team_schedule_hidden", "write_memo", "edit_memo");
        JsonNode editCard = card(bob, "edit_memo");
        assertThat(editCard.path("details").path("before").asText()).isEqualTo("장보기");
        assertThat(editCard.path("details").path("text").asText()).isEqualTo("장보기 우유");
        assertThat(editCard.path("details").path("open").path("memoId").asText())
                .isEqualTo(groceries);
        assertThat(editCard.path("details").path("edit").path("text").asText()).isEqualTo("장보기 우유");
        JsonNode hideCard = card(bob, "team_schedule_hidden");
        assertThat(hideCard.path("details").path("title").asText()).isEqualTo("토요일 러닝 7시");
        assertThat(hideCard.path("details").path("open").path("scheduleId").asText())
                .isEqualTo(running);

        for (String kind : List.of("team_schedule_hidden", "write_memo", "edit_memo")) {
            ResponseEntity<String> confirmed =
                    post("/v1/ai-actions/" + card(bob, kind).path("id").asText() + "/confirm", as(bob), "");
            assertThat(confirmed.getStatusCode())
                    .as(kind + " " + confirmed.getBody())
                    .isEqualTo(HttpStatus.OK);
        }

        assertThat(memoTexts(bob)).containsExactlyInAnyOrder("장보기 우유", "토요일 러닝 7시");
        assertThat(dismissals(running, bob)).isOne();
    }

    // ---- 돕는 것 ----

    private String memo(UUID owner, String text) throws Exception {
        ResponseEntity<String> written = post("/v1/memos", as(owner), "{\"text\":\"" + text + "\"}");
        assertThat(written.getStatusCode().is2xxSuccessful())
                .as(written.getBody())
                .isTrue();
        return json.readTree(written.getBody()).path("id").asText();
    }

    private List<String> memoTexts(UUID owner) throws Exception {
        JsonNode body = read(owner, "/v1/memos");
        JsonNode items = body.isArray() ? body : body.path("content");
        return java.util.stream.StreamSupport.stream(items.spliterator(), false)
                .map(item -> item.path("text").asText())
                .toList();
    }

    private int dismissals(String scheduleId, UUID user) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM team_schedule_dismissals WHERE schedule_id = ?::uuid AND user_id = ?",
                Integer.class,
                scheduleId,
                user);
    }

    private List<String> pendingKinds(UUID user) {
        return jdbc.queryForList(
                "SELECT kind FROM ai_pending_actions WHERE user_id = ? AND status = 'PENDING'", String.class, user);
    }

    /** 대화에 그려지는 그 종류의 카드. */
    private JsonNode card(UUID user, String kind) throws Exception {
        for (JsonNode turn : read(user, "/v1/ai-conversation").path("content")) {
            for (JsonNode action : turn.path("actions")) {
                if (kind.equals(action.path("kind").asText())) {
                    return action;
                }
            }
        }
        throw new AssertionError("no card of kind " + kind);
    }

    private String memoRefIn(AgentModelRequest request, String text) {
        return refWhere(request, "text", text);
    }

    private String refWhere(AgentModelRequest request, String field, String value) {
        try {
            for (JsonNode item : json.readTree(lastText(request)).path("items")) {
                if (value.equals(item.path(field).asText())) {
                    return item.path("ref").asText();
                }
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
        throw new IllegalStateException("not listed: " + value + " in " + lastText(request));
    }

    private String firstRefIn(AgentModelRequest request) {
        try {
            return json.readTree(lastText(request))
                    .path("items")
                    .get(0)
                    .path("ref")
                    .asText();
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    private static String lastText(AgentModelRequest request) {
        return request.messages().getLast().text();
    }

    private static AgentModelReply calls(ToolCall... calls) {
        return AgentModelReply.calls(calls);
    }

    private ToolCall call(String name, String arguments) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, json.readTree(arguments));
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    private String submit(UUID user, String text) {
        ResponseEntity<String> sent = post("/v1/schedule-interpretations", as(user), "{\"text\":\"" + text + "\"}");
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
