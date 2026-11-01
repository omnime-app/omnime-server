package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>차단은 둘 중 한 사람이 만든, 아직 정하지 않은 조율에서만 서로를 뺀다.</b> 정한 조율과 제3자의 조율은 그대로이고, "남은 사람이 모두 골랐으면
 * 조용히 마감"은 정말 모두 골랐을 때만, 그 조율에서만 일어난다.
 */
class BlockTimePollBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private record Four(UUID a, UUID b, UUID c, UUID d, String team) {}

    private Four four() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        UUID d = personWithPhoto("디");
        JsonNode team = team(c, "조율 모임");
        joined(a, team);
        joined(b, team);
        joined(d, team);
        return new Four(a, b, c, d, idOf(team));
    }

    private List<String> members(String pollId) {
        return jdbc.queryForList(
                "SELECT user_id::text FROM team_time_poll_members WHERE poll_id = ?::uuid AND left_at IS NULL",
                String.class,
                pollId);
    }

    private String statusOf(String pollId) {
        return jdbc.queryForObject("SELECT status FROM team_time_polls WHERE id = ?::uuid", String.class, pollId);
    }

    private void answered(UUID userId, String pollId) {
        assertThat(answerPoll(userId, pollId, "18:00").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void theirOpenPollDropsMyAnswerAndDisappearsForMeOnly() throws Exception {
        Four f = four();
        String pollId = poll(f.b(), f.team(), "비 조율").get("id").asText();
        answered(f.a(), pollId);
        answered(f.c(), pollId);

        block(f.a(), f.b());

        assertThat(members(pollId)).doesNotContain(f.a().toString()).contains(f.c().toString(), f.d().toString());
        assertThat(statusOf(pollId)).as("D가 아직 안 골랐으니 열려 있다").isEqualTo("OPEN");
        assertThat(status(f.a(), "/v1/time-polls/" + pollId)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(f.a(), "/v1/teams/" + f.team() + "/time-polls").toString())
                .doesNotContain(pollId);
        JsonNode forB = read(f.b(), "/v1/time-polls/" + pollId);
        assertThat(rowsOf(forB, f.a())).isEmpty();
        assertThat(forB.get("answeredCount").asInt()).isEqualTo(2);
        assertThat(forB.get("memberCount").asInt()).isEqualTo(3);
        assertAllPlain("b poll", forB);
        assertThat(read(f.c(), "/v1/time-polls/" + pollId).get("status").asText())
                .isEqualTo("OPEN");
        assertThat(read(f.d(), "/v1/teams/" + f.team() + "/time-polls").toString())
                .contains(pollId);
    }

    @Test
    void whenEveryoneLeftHasAnsweredItClosesSilentlyAndOnlyThatPoll() throws Exception {
        Four f = four();
        String theirs = poll(f.b(), f.team(), "비 조율").get("id").asText();
        String thirds = poll(f.c(), f.team(), "씨 조율").get("id").asText();
        answered(f.c(), theirs);
        answered(f.d(), theirs);
        answered(f.b(), thirds);
        answered(f.d(), thirds);
        pushes.clear();

        block(f.a(), f.b());

        assertThat(statusOf(theirs)).as("A만 남아 있었으니 빠지면 모두 고른 것").isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject(
                        "SELECT close_reason FROM team_time_polls WHERE id = ?::uuid", String.class, theirs))
                .isEqualTo("ALL_ANSWERED");
        assertThat(statusOf(thirds)).as("제3자의 조율은 A가 아직 안 골랐으니 그대로 열려 있다").isEqualTo("OPEN");
        assertThat(members(thirds)).contains(f.a().toString(), f.b().toString());
        awaitStaysFalse(
                Duration.ofMillis(500), () -> !pushes.deliveriesTo(f.a()).isEmpty());
        JsonNode forC = read(f.c(), "/v1/time-polls/" + thirds);
        assertAllPlain("c poll", forC);
        assertThat(rowsOf(forC.get("pending"), f.a())).hasSize(1);
    }

    @Test
    void aPollStillWaitingForSomeoneElseIsNotClosed() throws Exception {
        Four f = four();
        String theirs = poll(f.b(), f.team(), "비 조율").get("id").asText();
        answered(f.c(), theirs);

        block(f.a(), f.b());

        assertThat(statusOf(theirs)).as("D가 남았다").isEqualTo("OPEN");
        assertThat(rowsOf(read(f.b(), "/v1/time-polls/" + theirs).get("pending"), f.d()))
                .hasSize(1);
    }

    @Test
    void aDecidedPollIsHistoryAndKeepsBothAnswers() throws Exception {
        Four f = four();
        JsonNode created =
                poll(f.b(), f.team(), "정한 조율", ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + f.a() + "\"]");
        assertThat(created.get("creatorBlocked").asBoolean()).isFalse();
        String theirs = created.get("id").asText();
        answered(f.a(), theirs);
        assertThat(statusOf(theirs)).isEqualTo("CLOSED");
        JsonNode decided = json.readTree(post(
                        "/v1/time-polls/" + theirs + "/decide",
                        as(f.b()),
                        "{\"startAt\": \"" + pollDay() + "T18:00:00+09:00\"}")
                .getBody());
        assertThat(decided.get("status").asText()).isEqualTo("DECIDED");

        block(f.a(), f.b());

        assertThat(statusOf(theirs)).isEqualTo("DECIDED");
        assertThat(members(theirs)).as("정한 조율의 답은 기록이다").contains(f.a().toString());
        String schedule = decided.get("scheduleId").asText();
        assertThat(status(f.a(), "/v1/schedules/" + schedule))
                .as("정해서 생긴 일정에 A가 참석자면 남는다(차단 때 묻는 일정)")
                .isEqualTo(HttpStatus.OK);

        JsonNode forA = read(f.a(), "/v1/time-polls/" + theirs);
        assertThat(forA.get("creatorBlocked").asBoolean())
                .as("내가 차단한 사람이 만든 조율")
                .isTrue();
        assertThat(forA.get("creatorName").isNull()).isTrue();
        JsonNode forB = read(f.b(), "/v1/time-polls/" + theirs);
        assertThat(forB.get("creatorBlocked").asBoolean()).as("차단당한 쪽에는 표시가 없다").isFalse();
        assertThat(forB.get("creatorName").asText()).isEqualTo(nicknameOf(f.b()));
    }

    @Test
    void aCancelledPollStillListedForMeMarksItsBlockedCreator() throws Exception {
        Four f = four();
        String theirs = poll(
                        f.b(),
                        f.team(),
                        "그만둔 조율",
                        ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + f.a() + "\"]")
                .get("id")
                .asText();
        String thirds = poll(f.c(), f.team(), "씨 조율").get("id").asText();
        assertThat(send(f.b(), HttpMethod.DELETE, "/v1/time-polls/" + theirs, null)
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();

        block(f.a(), f.b());

        JsonNode forA = read(f.a(), "/v1/teams/" + f.team() + "/time-polls");
        assertThat(rowOf(forA, theirs).get("creatorBlocked").asBoolean()).isTrue();
        assertThat(rowOf(forA, theirs).get("creatorName").isNull()).isTrue();
        assertThat(rowOf(forA, thirds).get("creatorBlocked").asBoolean())
                .as("제3자의 조율은 표시가 없다")
                .isFalse();
        assertThat(rowOf(forA, thirds).get("creatorName").asText()).isEqualTo(nicknameOf(f.c()));
        JsonNode forB = read(f.b(), "/v1/teams/" + f.team() + "/time-polls");
        assertThat(rowOf(forB, theirs).get("creatorBlocked").asBoolean())
                .as("차단당한 쪽에는 표시가 없다")
                .isFalse();
    }

    private static JsonNode rowOf(JsonNode list, String pollId) {
        for (JsonNode row : list.get("items")) {
            if (row.get("id").asText().equals(pollId)) {
                return row;
            }
        }
        throw new AssertionError("no poll row " + pollId);
    }

    @Test
    void aClosedButUndecidedPollIsStillBeforeConfirmationSoMyAnswerIsDropped() throws Exception {
        Four f = four();
        String theirs = poll(
                        f.b(),
                        f.team(),
                        "마감한 조율",
                        ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + f.a() + "\", \"" + f.c() + "\"]")
                .get("id")
                .asText();
        answered(f.a(), theirs);
        answered(f.c(), theirs);
        assertThat(statusOf(theirs)).isEqualTo("CLOSED");

        block(f.a(), f.b());

        assertThat(members(theirs)).doesNotContain(f.a().toString()).contains(f.c().toString());
        JsonNode forB = read(f.b(), "/v1/time-polls/" + theirs);
        assertThat(rowsOf(forB, f.a())).isEmpty();
        assertThat(forB.get("answeredCount").asInt()).isEqualTo(2);
    }

    @Test
    void aThirdPartysPollCountsBothOfUsAndShowsEveryNameToItsCreator() throws Exception {
        Four f = four();
        String thirds = poll(f.c(), f.team(), "씨 조율").get("id").asText();
        answered(f.a(), thirds);
        answered(f.b(), thirds);

        block(f.a(), f.b());

        JsonNode forC = read(f.c(), "/v1/time-polls/" + thirds);
        assertAllPlain("c poll", forC);
        assertThat(forC.get("answeredCount").asInt()).isEqualTo(3);
        assertThat(forC.at("/cellCounts/0/count").asInt()).as("가능한 사람 수는 실제대로").isEqualTo(3);
        for (UUID member : List.of(f.a(), f.b(), f.d())) {
            JsonNode view = read(member, "/v1/time-polls/" + thirds);
            assertThat(view.get("answeredCount").asInt()).isEqualTo(3);
            assertThat(view.get("memberCount").asInt()).isEqualTo(4);
        }
    }

    @Test
    void aPollCreatedAfterTheBlockSkipsOnlyThePair() throws Exception {
        Four f = four();
        block(f.a(), f.b());

        String byA = poll(f.a(), f.team(), "에이 새 조율").get("id").asText();
        String byC = poll(f.c(), f.team(), "씨 새 조율").get("id").asText();

        assertThat(members(byA)).containsExactlyInAnyOrder(f.a().toString(), f.c().toString(), f.d().toString());
        assertThat(members(byC))
                .containsExactlyInAnyOrder(f.a().toString(), f.b().toString(), f.c().toString(), f.d().toString());
    }
}
