package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;

/**
 * 근무표·근무 바꾸기·물어보기의 권한을 실제 HTTP로 두 사람 이상 세워 본다(2026-10-31 권한 점검). 사람은 늘 같다.
 *
 * <ul>
 *   <li>A — 지금 모임장. 근무표를 만들고 근무도 한다
 *   <li>B·E·G — 근무할 멤버. E는 시험에 따라 근무표에서 빠진다
 *   <li>C — 모임 멤버지만 근무표에 없다
 *   <li>D — 모임 밖
 *   <li>F — 앞 모임장(모임을 만들고 A에게 넘겼다). 근무표에 없다
 * </ul>
 *
 * <p>막힐 때의 응답은 앱의 다른 화면과 같다 — 볼 수 없으면 404, 모임장 일이면 403, 지금 상태로는 못 하면 409, 끝난 모임에 쓰면 410.
 */
class RosterAuthorizationE2ETest extends RosterE2ESupport {

    @Autowired
    private RunRosterSolve runRosterSolve;

    // ---- 근무 바꾸기 — 두 사람과 모임장만 ----

    @Test
    void onlyThePairAndTheCurrentOwnerSeeOrAnswerASwap() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        String swap = give(cast.b(), roster, start, cast.e());
        String path = "/v1/roster-swaps/" + swap;

        for (UUID stranger : List.of(cast.c(), cast.d(), cast.f(), cast.g())) {
            assertThat(status(stranger, path)).as("요청 줄은 두 사람과 모임장만 본다").isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/accept", as(stranger), "{}").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/decline", as(stranger), "{}").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/cancel", as(stranger), "{}").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/approve", as(stranger), "{}").getStatusCode())
                    .as("앞 모임장도 이제 모임장이 아니다")
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/owner-alert", as(stranger), "{}").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
        for (UUID party : List.of(cast.a(), cast.b(), cast.e())) {
            assertThat(status(party, path)).isEqualTo(HttpStatus.OK);
        }
        assertThat(post(path + "/approve", as(cast.b()), "{}").getStatusCode())
                .as("요청한 사람은 승인하지 못한다")
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(path + "/reject", as(cast.e()), "{}").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code(post(path + "/approve", as(cast.a()), "{}")))
                .as("수락 전에는 승인할 것이 없다")
                .isEqualTo("ROSTER_SWAP_NOT_ALLOWED");
        assertThat(code(post(path + "/accept", as(cast.b()), "{}"))).isEqualTo("ROSTER_SWAP_NOT_ALLOWED");

        ResponseEntity<String> accepted = post(path + "/accept", as(cast.e()), "{}");
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(accepted.getBody()).get("status").asText()).isEqualTo("PENDING_APPROVAL");
        assertThat(post(path + "/approve", as(cast.f()), "{}").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> approved = post(path + "/approve", as(cast.a()), "{}");
        assertThat(approved.getStatusCode()).as(approved.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(approved.getBody()).get("status").asText()).isEqualTo("APPLIED");
        assertThat(code(post(path + "/cancel", as(cast.b()), "{}")))
                .as("반영된 뒤에는 취소할 것이 없다")
                .isEqualTo("ROSTER_SWAP_NOT_ALLOWED");
    }

    @Test
    void someoneTakenOffTheRosterLosesTheSwapsTheyWereIn() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        String swap = give(cast.b(), roster, start, cast.e());
        String path = "/v1/roster-swaps/" + swap;
        assertThat(post(path + "/accept", as(cast.e()), "{}").getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> removed = delete("/v1/rosters/" + roster + "/members/" + cast.e(), as(cast.a()));
        assertThat(removed.getStatusCode().is2xxSuccessful())
                .as(removed.getBody())
                .isTrue();

        assertThat(status(cast.e(), path)).as("빠진 사람은 자기 요청도 없는 것과 같다").isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post(path + "/cancel", as(cast.e()), "{}").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(cast.b(), path).get("status").asText())
                .as("남은 사람은 닫힌 것을 본다")
                .isEqualTo("STALE");
        assertThat(read(cast.a(), path).get("status").asText()).isEqualTo("STALE");
        assertThat(status(cast.e(), "/v1/rosters/" + roster + "/published")).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anOpenCallShowsEachInviteeOnlyTheirOwnRowUntilSomeoneTakesIt() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        ResponseEntity<String> asked = post(
                "/v1/rosters/" + roster + "/swaps",
                as(cast.b()),
                """
                {"kind": "OPEN_CALL", "from": {"date": "%s", "shiftId": "open"}, "message": "몸이 안 좋아요"}
                """
                        .formatted(start));
        assertThat(asked.getStatusCode()).as(asked.getBody()).isEqualTo(HttpStatus.CREATED);
        String path =
                "/v1/roster-swaps/" + json.readTree(asked.getBody()).get("id").asText();

        List<String> everyone = inviteesOf(read(cast.b(), path));
        assertThat(everyone).contains(cast.e().toString(), cast.g().toString());
        assertThat(inviteesOf(read(cast.e(), path))).containsExactly(cast.e().toString());
        assertThat(inviteesOf(read(cast.g(), path))).containsExactly(cast.g().toString());
        for (UUID stranger : List.of(cast.c(), cast.d(), cast.f())) {
            assertThat(status(stranger, path)).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(post(path + "/accept", as(stranger), "{}").getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }

        ResponseEntity<String> taken = post(path + "/accept", as(cast.g()), "{}");
        assertThat(taken.getStatusCode()).as(taken.getBody()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> late = get(path, as(cast.e()));
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(late)).isEqualTo("ROSTER_SWAP_TAKEN");
        assertThat(code(post(path + "/accept", as(cast.e()), "{}"))).isEqualTo("ROSTER_SWAP_TAKEN");
        assertThat(status(cast.c(), path)).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ---- 끝난 모임 — 보기만 ----

    @Test
    void anEndedTeamRefusesEveryMemberWriteWithGoneButKeepsTheReads() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        String swap = give(cast.b(), roster, start, cast.e());
        String requests = requestsRoster(cast);
        ResponseEntity<String> opened = post("/v1/rosters/" + requests + "/open-requests", as(cast.a()), "{}");
        assertThat(opened.getStatusCode()).as(opened.getBody()).isEqualTo(HttpStatus.OK);
        String ask = ask(cast.a(), roster, cast.g(), start.plusDays(3));

        jdbc.update("UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?::uuid", cast.teamId());

        Map<String, ResponseEntity<String>> writes = new java.util.LinkedHashMap<>();
        writes.put(
                "신청 보내기", send(cast.b(), HttpMethod.PUT, "/v1/rosters/" + requests + "/requests/me", "{\"days\": []}"));
        writes.put(
                "근무 바꾸기 요청",
                post(
                        "/v1/rosters/" + roster + "/swaps",
                        as(cast.g()),
                        """
                        {"kind": "GIVE", "from": {"date": "%s", "shiftId": "open"}, "targetUserId": "%s"}
                        """
                                .formatted(start.plusDays(2), cast.e())));
        writes.put(
                "물을 사람이 없을 때 모임장에게 알리기",
                post(
                        "/v1/rosters/" + roster + "/swap-owner-alerts",
                        as(cast.g()),
                        "{\"date\": \"%s\", \"shiftId\": \"open\"}".formatted(start.plusDays(2))));
        writes.put("수락", post("/v1/roster-swaps/" + swap + "/accept", as(cast.e()), "{}"));
        writes.put("거절", post("/v1/roster-swaps/" + swap + "/decline", as(cast.e()), "{}"));
        writes.put("취소", post("/v1/roster-swaps/" + swap + "/cancel", as(cast.b()), "{}"));
        writes.put("모임장에게 알리기", post("/v1/roster-swaps/" + swap + "/owner-alert", as(cast.b()), "{}"));
        writes.put("물어보기 맡기", post("/v1/roster-asks/" + ask + "/accept", as(cast.g()), "{}"));
        writes.put("물어보기 어려워요", post("/v1/roster-asks/" + ask + "/decline", as(cast.g()), "{}"));
        writes.forEach((what, response) -> {
            assertThat(response.getStatusCode())
                    .as(what + " " + response.getBody())
                    .isEqualTo(HttpStatus.GONE);
            assertThat(response.getBody()).as(what).contains("TEAM_ENDED");
        });
        assertThat(post("/v1/roster-swaps/" + swap + "/approve", as(cast.a()), "{}")
                        .getStatusCode())
                .as("모임장 쓰기와 같은 410")
                .isEqualTo(HttpStatus.GONE);

        assertThat(read(cast.e(), "/v1/roster-swaps/" + swap).get("status").asText())
                .as("보기는 그대로")
                .isEqualTo("PENDING_ACCEPT");
        assertThat(status(cast.b(), "/v1/rosters/" + roster + "/published")).isEqualTo(HttpStatus.OK);
        assertThat(status(cast.b(), "/v1/rosters/" + requests + "/requests/me")).isEqualTo(HttpStatus.OK);
        assertThat(status(cast.g(), "/v1/roster-asks/" + ask)).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("SELECT status FROM roster_asks WHERE id = ?::uuid", String.class, ask))
                .isEqualTo("PENDING");
    }

    // ---- 다른 근무표·모임의 id 섞기 ----

    @Test
    void idsFromAnotherTeamOrRosterOrADeletedRosterAreNotFound() throws Exception {
        Cast cast = cast();
        JsonNode other = team(cast.a(), "다른팀");
        String otherTeam = idOf(other);
        joined(cast.b(), other);
        String otherTemplate = template(cast.a(), otherTeam);

        ResponseEntity<String> borrowed = post(
                "/v1/teams/" + cast.teamId() + "/rosters",
                as(cast.a()),
                """
                {"title": "빌린 규칙", "startDate": "%s", "endDate": "%s", "mode": "DIRECT", "templateId": "%s",
                 "members": [{"userId": "%s", "positionIds": ["barista"]}]}
                """
                        .formatted(start, start.plusDays(13), otherTemplate, cast.b()));
        assertThat(borrowed.getStatusCode()).as("다른 모임의 근무 규칙으로는 만들 수 없다").isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(cast.a(), "/v1/teams/" + cast.teamId() + "/roster-templates/" + otherTemplate))
                .isEqualTo(HttpStatus.NOT_FOUND);

        String mine = published(cast);
        String theirs = requestsRosterIn(cast.a(), otherTeam, List.of(cast.a(), cast.b()));
        assertThat(post("/v1/rosters/" + theirs + "/open-requests", as(cast.a()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(post("/v1/rosters/" + theirs + "/close-requests", as(cast.a()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String run = read(cast.a(), "/v1/rosters/" + theirs + "/solve-runs/latest")
                .get("runId")
                .asText();
        runRosterSolve.run(UUID.fromString(run));
        JsonNode solved = read(cast.a(), "/v1/rosters/" + theirs + "/solve-runs/latest");
        assertThat(solved.get("candidates")).as(solved.toString()).isNotEmpty();
        String candidate = solved.at("/candidates/0/candidateId").asText();

        assertThat(status(cast.a(), "/v1/rosters/" + mine + "/solve-runs/" + run))
                .as("다른 근무표의 계산")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(cast.a(), "/v1/rosters/" + mine + "/candidates/" + candidate))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/v1/rosters/" + mine + "/candidates/" + candidate + "/choose", as(cast.a()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/v1/rosters/" + mine + "/candidates/" + candidate + "/apply-fill", as(cast.a()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(cast.a(), "/v1/rosters/" + theirs + "/candidates/" + candidate))
                .as("제 근무표로는 보인다 — 막힘이 시험의 헛돎이 아니다")
                .isEqualTo(HttpStatus.OK);

        String swap = give(cast.b(), mine, start, cast.e());
        String ask = ask(cast.a(), mine, cast.g(), start.plusDays(3));
        assertThat(delete("/v1/rosters/" + mine, as(cast.a())).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        for (UUID party : List.of(cast.a(), cast.b(), cast.e())) {
            assertThat(status(party, "/v1/roster-swaps/" + swap)).isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(post("/v1/roster-swaps/" + swap + "/cancel", as(cast.b()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(cast.g(), "/v1/roster-asks/" + ask)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/v1/roster-asks/" + ask + "/accept", as(cast.g()), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ---- 게시된 표의 개인 조건 ----

    /**
     * 할 수 있는 포지션·주 최대 근무 일수는 그 근무표 모임의 모임장과 자기 줄만 본다. 모임장이라는 자리는 근무표마다다 — T1의 모임장 A도 T2에서는 멤버라
     * 가려진 표를 받는다. 값은 그 근무표의 멤버 줄에서만 온다(같은 사람이 두 근무표에 다른 값이어도 섞이지 않는다). 칸의 근무·포지션은 그대로 보인다.
     */
    @Test
    void personalLimitsShowOnlyToThatRostersOwnerAndToEachMemberForThemselves() throws Exception {
        UUID a = person("모임장");
        UUID b = person("민지");
        UUID y = person("다른모임장");
        JsonNode first = team(a, "카페팀");
        joined(b, first);
        JsonNode second = team(y, "빵집");
        joined(a, second);
        joined(b, second);
        String t1 = rosterWithLimits(a, idOf(first), Map.of(a, 4, b, 3), List.of(a, b));
        String t2 = rosterWithLimits(y, idOf(second), Map.of(y, 6, a, 2, b, 5), List.of(y, a, b));

        JsonNode ownersView = read(a, "/v1/rosters/" + t1 + "/published");
        assertThat(row(ownersView, b).get("weeklyMaxDays").asInt())
                .as("이 근무표의 값")
                .isEqualTo(3);
        assertThat(row(ownersView, b).get("positionIds")).hasSize(1);
        assertThat(row(ownersView, a).get("weeklyMaxDays").asInt()).isEqualTo(4);

        JsonNode membersView = read(b, "/v1/rosters/" + t1 + "/published");
        assertThat(row(membersView, b).get("weeklyMaxDays").asInt())
                .as("자기 줄은 본다")
                .isEqualTo(3);
        assertThat(row(membersView, b).get("positionIds")).hasSize(1);
        assertThat(row(membersView, a).get("weeklyMaxDays").isNull()).isTrue();
        assertThat(row(membersView, a).get("positionIds").isNull()).isTrue();
        assertThat(membersView.get("assignments")).as("칸의 근무·포지션은 그대로").anySatisfy(cell -> {
            assertThat(cell.get("userId").asText()).isEqualTo(a.toString());
            assertThat(cell.get("positionId").asText()).isEqualTo("barista");
        });

        JsonNode asMemberElsewhere = read(a, "/v1/rosters/" + t2 + "/published");
        assertThat(row(asMemberElsewhere, a).get("weeklyMaxDays").asInt())
                .as("T2의 자기 줄 값 — T1의 값이 아니다")
                .isEqualTo(2);
        assertThat(row(asMemberElsewhere, b).get("weeklyMaxDays").isNull())
                .as("T1의 모임장이어도 T2에서는 남의 값을 못 본다")
                .isTrue();
        assertThat(row(asMemberElsewhere, b).get("positionIds").isNull()).isTrue();
        assertThat(row(asMemberElsewhere, y).get("weeklyMaxDays").isNull()).isTrue();
        JsonNode secondOwner = read(y, "/v1/rosters/" + t2 + "/published");
        assertThat(row(secondOwner, b).get("weeklyMaxDays").asInt()).isEqualTo(5);
        assertThat(row(secondOwner, a).get("weeklyMaxDays").asInt()).isEqualTo(2);
    }
}
