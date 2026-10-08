package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>초대와 알림은 모임장·보낸 사람이 차단 관계일 때만 막힌다.</b> 링크는 사람이 아니라 모임에 붙어 있으므로 누가 건넸든 상관없고, 모임장이 바뀌면
 * 판단도 지금의 모임장으로 바뀐다. 알림은 상대가 일으킨 것만 빠지고 모임 전체의 일과 제3자가 일으킨 일은 그대로 간다.
 */
class BlockInviteAndPushE2ETest extends BlockBoundaryE2ESupport {

    private ResponseEntity<String> resolveByCode(UUID userId, JsonNode team) {
        return post(
                "/v1/team-invites/resolve",
                as(userId),
                "{\"code\": \"" + team.at("/invite/code").asText() + "\"}");
    }

    private ResponseEntity<String> joinByCode(UUID userId, JsonNode team) {
        return post(
                "/v1/team-invites/join",
                as(userId),
                "{\"code\": \"" + team.at("/invite/code").asText() + "\"}");
    }

    private String blockedReason(ResponseEntity<String> resolved) throws Exception {
        assertThat(resolved.getStatusCode()).as(resolved.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(resolved.getBody()).path("blockedReason").asText(null);
    }

    @Test
    void myTeamDoesNotExistForThemByLinkOrCodeAndTheirTeamTellsMeWhy() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        JsonNode mine = team(a, "에이 모임");
        JsonNode theirs = team(b, "비 모임");

        block(a, b);

        for (ResponseEntity<String> hidden :
                List.of(resolveInvite(b, mine), resolveByCode(b, mine), join(b, mine), joinByCode(b, mine))) {
            assertThat(hidden.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(code(hidden)).isEqualTo("TEAM_INVITE_NOT_FOUND");
            assertThat(hidden.getBody())
                    .doesNotContain("에이 모임")
                    .doesNotContain("ownerId")
                    .doesNotContain(a.toString());
        }
        assertThat(blockedReason(resolveInvite(a, theirs))).isEqualTo("TEAM_OWNER_BLOCKED");
        assertThat(json.readTree(resolveInvite(a, theirs).getBody())
                        .get("ownerId")
                        .asText())
                .as("내가 차단한 모임장도 미리보기에는 실린다 — 차단 풀기·신고를 그 사람으로 건다")
                .isEqualTo(b.toString());
        assertThat(blockedReason(resolveByCode(a, theirs))).isEqualTo("TEAM_OWNER_BLOCKED");
        ResponseEntity<String> refused = joinByCode(a, theirs);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code(refused)).isEqualTo("TEAM_OWNER_BLOCKED");
    }

    @Test
    void aLinkPassedOnToSomeoneElseWorksNormally() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        UUID c = person("씨");
        UUID d = person("디");
        JsonNode mine = team(a, "에이 모임");
        JsonNode theirs = team(b, "비 모임");
        JsonNode thirds = team(c, "씨 모임");
        joined(a, thirds);

        block(a, b);

        assertThat(blockedReason(resolveInvite(c, theirs))).as("B의 링크를 받은 C").isNull();
        assertThat(blockedReason(resolveInvite(d, mine))).as("A의 링크를 받은 D").isNull();
        assertThat(json.readTree(resolveInvite(c, theirs).getBody())
                        .get("ownerId")
                        .asText())
                .isEqualTo(b.toString());
        assertThat(json.readTree(resolveInvite(d, mine).getBody())
                        .get("ownerId")
                        .asText())
                .isEqualTo(a.toString());
        joined(c, theirs);
        joined(d, mine);
        assertThat(blockedReason(resolveInvite(b, thirds)))
                .as("A가 멤버인 제3자 모임은 B에게 열려 있다")
                .isNull();
        joined(b, thirds);
    }

    @Test
    void theCurrentOwnerDecidesAfterOwnershipMoves() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        UUID c = person("씨");
        JsonNode toB = team(c, "B가 넘겨받을 모임");
        JsonNode fromB = team(b, "B가 넘겨줄 모임");
        joined(b, toB);
        joined(c, fromB);
        block(a, b);
        assertThat(blockedReason(resolveInvite(a, toB))).isNull();
        assertThat(blockedReason(resolveInvite(a, fromB))).isEqualTo("TEAM_OWNER_BLOCKED");

        assertThat(send(c, HttpMethod.PUT, "/v1/teams/" + idOf(toB) + "/owner", "{\"userId\": \"" + b + "\"}")
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        assertThat(send(b, HttpMethod.PUT, "/v1/teams/" + idOf(fromB) + "/owner", "{\"userId\": \"" + c + "\"}")
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();

        assertThat(blockedReason(resolveInvite(a, toB))).as("이제 B가 모임장").isEqualTo("TEAM_OWNER_BLOCKED");
        assertThat(blockedReason(resolveInvite(a, fromB)))
                .as("이제 C가 모임장 — B는 멤버일 뿐이다")
                .isNull();
        joined(a, fromB);
    }

    @Test
    void onlyJoinRequestsBetweenThePairDisappear() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        UUID c = person("씨");
        UUID d = person("디");
        JsonNode mine = team(a, "에이 승인 모임", "APPROVAL");
        JsonNode theirs = team(b, "비 승인 모임", "APPROVAL");
        JsonNode thirds = team(c, "씨 승인 모임", "APPROVAL");
        join(b, mine);
        join(d, mine);
        join(a, theirs);
        join(d, theirs);
        join(a, thirds);
        join(b, thirds);

        block(a, b);

        assertThat(requesters(a, mine)).containsExactly(d.toString());
        assertThat(requesters(b, theirs)).containsExactly(d.toString());
        assertThat(requesters(c, thirds)).containsExactlyInAnyOrder(a.toString(), b.toString());
    }

    private List<String> requesters(UUID owner, JsonNode team) throws Exception {
        JsonNode requests = read(owner, "/v1/teams/" + idOf(team) + "/join-requests");
        return personRows(requests).stream()
                .map(row -> row.get("userId").asText())
                .toList();
    }

    @Test
    void pushesCausedByTheOtherAreDroppedOnlyBetweenThePair() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        UUID c = person("씨");
        JsonNode team = team(c, "알림 모임");
        joined(a, team);
        joined(b, team);
        String byA = teamSchedule(a, idOf(team), "에이 일정");
        String byB = teamSchedule(b, idOf(team), "비 일정");
        attend(b, byA);
        attend(c, byA);
        attend(a, byB);
        attend(c, byB);
        block(a, b);
        pushes.clear();

        assertThat(delete("/v1/schedules/" + byA + "/members/me", as(b))
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        assertThat(delete("/v1/schedules/" + byB + "/members/me", as(a))
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        assertThat(delete("/v1/schedules/" + byA + "/members/me", as(c))
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        assertThat(delete("/v1/schedules/" + byB + "/members/me", as(c))
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();

        awaitUntil(
                Duration.ofSeconds(5),
                () -> pushes.deliveriesTo(a).size() == 1
                        && pushes.deliveriesTo(b).size() == 1);
        awaitStaysFalse(
                Duration.ofMillis(500),
                () -> pushes.deliveriesTo(a).size() > 1
                        || pushes.deliveriesTo(b).size() > 1);
        assertThat(pushes.deliveriesTo(a).getFirst().notification().body())
                .as("A에게 간 것은 C가 나간 알림 하나")
                .contains(nicknameOf(c));
        assertThat(pushes.deliveriesTo(b).getFirst().notification().body()).contains(nicknameOf(c));
    }

    @Test
    void teamWidePushesAndThirdPartyActionsStillReachBoth() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        UUID c = person("씨");
        JsonNode team = team(c, "알림 모임");
        joined(a, team);
        joined(b, team);
        String pollId = poll(c, idOf(team), "씨 조율").get("id").asText();
        answerPoll(a, pollId, "18:00");
        block(a, b);
        pushes.clear();

        String byC = teamSchedule(c, idOf(team), "씨 새 일정");
        awaitUntil(
                Duration.ofSeconds(5),
                () -> !pushes.deliveriesTo(a).isEmpty()
                        && !pushes.deliveriesTo(b).isEmpty());
        answerPoll(b, pollId, "18:00");
        assertThat(read(c, "/v1/time-polls/" + pollId).get("status").asText()).isEqualTo("CLOSED");
        pushes.clear();
        ResponseEntity<String> decided = post(
                "/v1/time-polls/" + pollId + "/decide", as(c), "{\"startAt\": \"" + pollDay() + "T18:00:00+09:00\"}");
        assertThat(decided.getStatusCode()).isEqualTo(HttpStatus.OK);

        awaitUntil(
                Duration.ofSeconds(5),
                () -> !pushes.deliveriesTo(a).isEmpty()
                        && !pushes.deliveriesTo(b).isEmpty());
        assertThat(byC).isNotBlank();
    }
}
