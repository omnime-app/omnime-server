package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>차단과 상관없는 사람이 차단된 것처럼 보이지 않는다.</b> 한 모임 안에 A·B·C·D가 있고 일정·신청·조율·공유가 얽혀 있다. 사람 줄이 나오는 응답을
 * 사람마다 전부 훑어, 차단이 없을 때는 아무도 가려지지 않고, A가 B를 차단하면 그 둘 사이에서만 그 방향대로 가려지는지 본다.
 */
class BlockFalsePositiveE2ETest extends BlockBoundaryE2ESupport {

    /**
     * C가 모임장인 모임에 A·B·D가 있다. C의 일정에는 셋 다 참석, A의 일정에는 B·C·D가, B의 일정에는 C·D가 참석. C의 골라 묻는 일정에 A·B가 신청.
     * C의 조율에 A가 답했고 B·D는 아직. C의 공유 일정에 A·B·D가 함께하고 A가 마지막으로 고쳤다.
     */
    private record World(
            UUID a,
            UUID b,
            UUID c,
            UUID d,
            JsonNode team,
            String teamId,
            String byC,
            String byA,
            String byB,
            String selectedByC,
            String pollByC,
            String sharedByC) {}

    private World world() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        UUID d = personWithPhoto("디");
        JsonNode team = team(c, "제3자 모임");
        String teamId = idOf(team);
        joined(a, team);
        joined(b, team);
        joined(d, team);
        String byC = teamSchedule(c, teamId, "씨 일정");
        attend(a, byC);
        attend(b, byC);
        attend(d, byC);
        String byA = teamSchedule(a, teamId, "에이 일정");
        attend(c, byA);
        attend(d, byA);
        attend(b, byA);
        String byB = teamSchedule(b, teamId, "비 일정");
        attend(c, byB);
        attend(d, byB);
        String selectedByC = teamSchedule(
                c,
                teamId,
                "씨 골라 묻기",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + d + "\"], \"applyOpen\": true");
        apply(a, selectedByC);
        apply(b, selectedByC);
        String pollByC = poll(c, teamId, "씨 조율").get("id").asText();
        assertThat(answerPoll(a, pollByC, "19:00").getStatusCode()).isEqualTo(HttpStatus.OK);
        String sharedByC = personalSchedule(c, "씨 공유");
        String token = shareLink(c, sharedByC);
        for (UUID joiner : List.of(a, b, d)) {
            assertThat(acceptLink(joiner, token).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<String> edited =
                send(a, HttpMethod.PATCH, "/v1/schedules/" + sharedByC, "{\"location\": \"강남역\"}");
        assertThat(edited.getStatusCode()).as(edited.getBody()).isEqualTo(HttpStatus.OK);
        return new World(a, b, c, d, team, teamId, byC, byA, byB, selectedByC, pollByC, sharedByC);
    }

    /** 이 사람이 열 수 있어야 하는 화면 전부. 열리지 않으면 그 자체가 실패다. */
    private Map<String, JsonNode> views(World w, UUID viewer) throws Exception {
        Map<String, String> paths = new LinkedHashMap<>();
        paths.put("members", "/v1/teams/" + w.teamId() + "/members");
        paths.put("schedules", "/v1/teams/" + w.teamId() + "/schedules?limit=50");
        paths.put("polls", "/v1/teams/" + w.teamId() + "/time-polls");
        paths.put("poll", "/v1/time-polls/" + w.pollByC());
        paths.put("byC", "/v1/schedules/" + w.byC());
        paths.put("shared", "/v1/schedules/" + w.sharedByC());
        paths.put("sharing", "/v1/schedules/" + w.sharedByC() + "/sharing");
        paths.put("meSharingReceived", "/v1/me/sharing?side=RECEIVED&limit=50");
        if (viewer.equals(w.c())) {
            paths.put("responsesByC", "/v1/schedules/" + w.byC() + "/team/responses");
            paths.put("applications", "/v1/schedules/" + w.selectedByC() + "/team/applications");
            paths.put("meSharingOwned", "/v1/me/sharing?side=OWNED&limit=50");
        }
        if (viewer.equals(w.a())) {
            paths.put("byA", "/v1/schedules/" + w.byA());
            paths.put("responsesByA", "/v1/schedules/" + w.byA() + "/team/responses");
            paths.put("leavePreview", "/v1/teams/" + w.teamId() + "/leave-preview");
        }
        if (viewer.equals(w.b())) {
            paths.put("byB", "/v1/schedules/" + w.byB());
            paths.put("responsesByB", "/v1/schedules/" + w.byB() + "/team/responses");
        }
        Map<String, JsonNode> views = new LinkedHashMap<>();
        for (Map.Entry<String, String> path : paths.entrySet()) {
            views.put(path.getKey(), read(viewer, path.getValue()));
        }
        return views;
    }

    private void assertEveryView(World w, UUID viewer, Map<UUID, Seen> special) throws Exception {
        for (Map.Entry<String, JsonNode> view : views(w, viewer).entrySet()) {
            assertPeople(nicknameOf(viewer) + "/" + view.getKey(), view.getValue(), special);
        }
    }

    @Test
    void withNoBlockAnywhereNobodyLooksBlockedOrNameless() throws Exception {
        World w = world();

        for (UUID viewer : List.of(w.a(), w.b(), w.c(), w.d())) {
            assertEveryView(w, viewer, Map.of());
        }
        JsonNode shared = read(w.b(), "/v1/schedules/" + w.sharedByC());
        assertThat(shared.at("/sharing/ownerName").asText()).isEqualTo(nicknameOf(w.c()));
        assertThat(shared.at("/sharing/ownerBlocked").asBoolean()).isFalse();
        assertThat(shared.at("/lastEdit/name").asText()).isEqualTo(nicknameOf(w.a()));
        assertThat(shared.at("/lastEdit/blocked").asBoolean()).isFalse();
        assertThat(shared.at("/lastEdit/photoUrl").isNull()).isFalse();
        JsonNode received = read(w.d(), "/v1/me/sharing?side=RECEIVED&limit=50");
        assertThat(received.at("/content/0/ownerName").asText()).isEqualTo(nicknameOf(w.c()));
        assertThat(received.at("/content/0/ownerBlocked").asBoolean()).isFalse();
        assertThat(read(w.a(), "/v1/me/blocks").get("items")).isEmpty();
    }

    @Test
    void aBlockHidesOnlyThePairFromEachOtherInTheirOwnDirection() throws Exception {
        World w = world();
        Map<String, JsonNode> thirdBefore = views(w, w.c());
        Map<String, JsonNode> outsiderBefore = views(w, w.d());

        block(w.a(), w.b());

        assertThat(views(w, w.c())).as("C는 아무것도 달라지지 않는다").isEqualTo(thirdBefore);
        assertThat(views(w, w.d())).as("D는 아무것도 달라지지 않는다").isEqualTo(outsiderBefore);
        assertEveryView(w, w.a(), seen(w.b(), Seen.BLOCKED_BY_ME));
        assertEveryView(w, w.b(), seen(w.a(), Seen.NAMELESS));

        JsonNode members = read(w.a(), "/v1/teams/" + w.teamId() + "/members");
        assertThat(members).as("멤버 수는 실제대로").hasSize(4);
        assertThat(rowsOf(members, w.b()))
                .singleElement()
                .satisfies(row -> assertThat(row.get("blocked").asBoolean()).isTrue());
        assertThat(teamScheduleRow(w.a(), w.teamId(), w.byC())
                        .get("participantCount")
                        .asInt())
                .as("참석 인원도 실제대로")
                .isEqualTo(teamScheduleRow(w.c(), w.teamId(), w.byC())
                        .get("participantCount")
                        .asInt());
        JsonNode sharedForB = read(w.b(), "/v1/schedules/" + w.sharedByC());
        assertThat(sharedForB.at("/lastEdit/name").isNull())
                .as("B에게는 A가 고친 기록의 이름이 없다")
                .isTrue();
        assertThat(sharedForB.at("/lastEdit/blocked").asBoolean()).isFalse();
        assertThat(sharedForB.at("/sharing/ownerName").asText()).isEqualTo(nicknameOf(w.c()));
        JsonNode sharedForA = read(w.a(), "/v1/schedules/" + w.sharedByC());
        assertThat(sharedForA.at("/lastEdit/name").asText()).as("A 자신의 기록은 그대로").isEqualTo(nicknameOf(w.a()));
        assertThat(read(w.b(), "/v1/me/blocks").get("items"))
                .as("B의 목록에는 아무도 없다")
                .isEmpty();
    }

    @Test
    void onlyTheBlockerSeesTheMark() throws Exception {
        World w = world();

        block(w.a(), w.b());

        JsonNode byB = read(w.b(), "/v1/teams/" + w.teamId() + "/members");
        assertThat(rowsOf(byB, w.a())).singleElement().satisfies(row -> {
            assertThat(row.get("blocked").asBoolean()).as("차단당한 쪽에는 표시가 없다").isFalse();
            assertThat(row.get("name").isNull()).isTrue();
        });
        for (UUID viewer : List.of(w.c(), w.d())) {
            JsonNode members = read(viewer, "/v1/teams/" + w.teamId() + "/members");
            for (JsonNode row : members) {
                assertThat(row.get("blocked").asBoolean())
                        .as("제3자에게는 누구도 차단된 사람이 아니다")
                        .isFalse();
            }
        }
    }

    @Test
    void aWithdrawnMemberIsNamelessButNeverMarkedBlocked() throws Exception {
        UUID owner = personWithPhoto("모임장");
        UUID leaving = personWithPhoto("떠난 사람");
        UUID staying = personWithPhoto("남은 사람");
        JsonNode team = team(owner, "탈퇴 모임");
        joined(leaving, team);
        joined(staying, team);
        String schedule = teamSchedule(owner, idOf(team), "정기 모임");
        attend(leaving, schedule);
        attend(staying, schedule);

        withdraw(leaving);

        for (UUID viewer : List.of(owner, staying)) {
            JsonNode members = read(viewer, "/v1/teams/" + idOf(team) + "/members");
            for (JsonNode row : members) {
                assertThat(row.get("blocked").asBoolean())
                        .as("탈퇴한 사람도, 남은 사람도 차단 표시가 없다")
                        .isFalse();
            }
            assertThat(rowsOf(members, staying).getFirst().get("name").asText()).isEqualTo(nicknameOf(staying));
            JsonNode row = teamScheduleRow(viewer, idOf(team), schedule);
            for (JsonNode person : personRows(row)) {
                assertThat(person.get("blocked").asBoolean()).isFalse();
            }
        }
        JsonNode responses = read(owner, "/v1/schedules/" + schedule + "/team/responses");
        for (JsonNode row : personRows(responses)) {
            assertThat(row.get("blocked").asBoolean()).isFalse();
        }
        assertThat(rowsOf(responses, staying))
                .singleElement()
                .satisfies(row -> assertThat(row.get("name").asText()).isEqualTo(nicknameOf(staying)));
    }

    @Test
    void blockingOneOfTwoLookAlikeNamesLeavesTheOtherAlone() throws Exception {
        UUID me = personWithPhoto("나");
        UUID sky = personWithPhoto("하늘");
        UUID otherSky = personWithPhoto("하늘이");
        JsonNode team = team(me, "같은 이름 모임");
        joined(sky, team);
        joined(otherSky, team);
        String bySky = teamSchedule(otherSky, idOf(team), "다른 하늘의 일정");

        block(me, sky);

        JsonNode members = read(me, "/v1/teams/" + idOf(team) + "/members");
        assertPeople("members", members, seen(sky, Seen.BLOCKED_BY_ME));
        assertThat(rowsOf(members, otherSky).getFirst().get("name").asText()).isEqualTo(nicknameOf(otherSky));
        assertThat(teamScheduleIds(me, idOf(team), "UPCOMING"))
                .as("이름이 닮은 다른 사람이 만든 일정은 그대로 보인다")
                .contains(bySky);
        assertThat(status(me, "/v1/schedules/" + bySky)).isEqualTo(HttpStatus.OK);
        JsonNode blocked = read(me, "/v1/me/blocks");
        assertThat(blocked.get("items"))
                .singleElement()
                .satisfies(row -> assertThat(row.get("userId").asText()).isEqualTo(sky.toString()));
    }

    @Test
    void afterAMutualBlockOneSideUnblockingLeavesTheOtherSideBlock() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        JsonNode team = team(c, "서로 차단 모임");
        joined(a, team);
        joined(b, team);
        String byB = teamSchedule(b, idOf(team), "비 일정");
        String byA = teamSchedule(a, idOf(team), "에이 일정");

        block(a, b);
        block(b, a);
        assertPeople("a", read(a, "/v1/teams/" + idOf(team) + "/members"), seen(b, Seen.BLOCKED_BY_ME));
        assertPeople("b", read(b, "/v1/teams/" + idOf(team) + "/members"), seen(a, Seen.BLOCKED_BY_ME));

        unblock(b, a);

        assertPeople("a", read(a, "/v1/teams/" + idOf(team) + "/members"), seen(b, Seen.BLOCKED_BY_ME));
        assertPeople("b", read(b, "/v1/teams/" + idOf(team) + "/members"), seen(a, Seen.NAMELESS));
        assertThat(status(a, "/v1/schedules/" + byB))
                .as("A의 차단이 남아 있으니 B의 일정은 여전히 안 보인다")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(b, "/v1/schedules/" + byA)).isEqualTo(HttpStatus.NOT_FOUND);
        assertAllPlain("c", read(c, "/v1/teams/" + idOf(team) + "/members"));

        unblock(a, b);

        assertAllPlain("a", read(a, "/v1/teams/" + idOf(team) + "/members"));
        assertAllPlain("b", read(b, "/v1/teams/" + idOf(team) + "/members"));
        assertThat(status(a, "/v1/schedules/" + byB)).isEqualTo(HttpStatus.OK);
        assertThat(status(b, "/v1/schedules/" + byA)).isEqualTo(HttpStatus.OK);
    }

    @Test
    void unblockingRestoresEverythingAtOnceExceptWhatWasRemovedAndBlockingAgainWorks() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        JsonNode shared = team(c, "제3자 모임");
        joined(a, shared);
        joined(b, shared);
        JsonNode bTeam = team(b, "비의 모임");
        String joinedByB = teamSchedule(b, idOf(shared), "참석하던 비 일정");
        String watchedByB = teamSchedule(b, idOf(shared), "보기만 하던 비 일정");
        attend(a, joinedByB);
        String bPersonal = personalSchedule(b, "비 공유");
        String bLink = shareLink(b, bPersonal);

        block(a, b, ", \"cancelAttendanceEventIds\": [\"" + joinedByB + "\"]");
        assertThat(resolveInvite(a, bTeam).getBody()).contains("TEAM_OWNER_BLOCKED");
        assertThat(acceptLink(a, bLink).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        unblock(a, b);

        assertAllPlain("members", read(a, "/v1/teams/" + idOf(shared) + "/members"));
        assertAllPlain("members", read(b, "/v1/teams/" + idOf(shared) + "/members"));
        assertThat(status(a, "/v1/schedules/" + watchedByB)).isEqualTo(HttpStatus.OK);
        JsonNode cancelled = read(a, "/v1/schedules/" + joinedByB);
        assertThat(cancelled.at("/team/myPlace").asText())
                .as("취소한 참석은 되돌리지 않는다(U1) — 보이기만 한다")
                .isNotEqualTo("PARTICIPANT");
        assertThat(json.readTree(resolveInvite(a, bTeam).getBody())
                        .path("blockedReason")
                        .isNull())
                .as("초대 미리보기가 곧바로 정상")
                .isTrue();
        assertThat(acceptLink(a, bLink).getStatusCode()).isEqualTo(HttpStatus.OK);
        pushes.clear();
        String afterUnblock = teamSchedule(b, idOf(shared), "푼 뒤 비 일정");
        awaitUntil(
                java.time.Duration.ofSeconds(5), () -> !pushes.deliveriesTo(a).isEmpty());
        assertThat(jdbc.queryForList(
                        "SELECT user_id FROM team_schedule_requests WHERE schedule_id = ?::uuid",
                        UUID.class,
                        afterUnblock))
                .as("푼 뒤 새 일정은 A에게도 간다")
                .contains(a, c);

        block(a, b);

        assertPeople("members", read(a, "/v1/teams/" + idOf(shared) + "/members"), seen(b, Seen.BLOCKED_BY_ME));
        assertThat(status(a, "/v1/schedules/" + watchedByB)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(a, "/v1/schedules/" + bPersonal))
                .as("링크로 함께하게 된 공유 일정은 멤버라서 남는다")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void blockingSomeoneIShareNothingWithChangesNothingElse() throws Exception {
        World w = world();
        UUID stranger = personWithPhoto("모르는 사람");
        Map<String, JsonNode> before = views(w, w.a());
        Map<String, JsonNode> theirBefore = views(w, w.b());

        block(w.a(), stranger);

        assertThat(views(w, w.a())).isEqualTo(before);
        assertThat(views(w, w.b())).isEqualTo(theirBefore);
        assertThat(read(w.a(), "/v1/me/blocks").get("items")).hasSize(1);
    }

    @Test
    void refusesSelfUnknownAndWithdrawnPeople() throws Exception {
        UUID me = person("나");
        UUID gone = person("떠난 사람");
        withdraw(gone);

        ResponseEntity<String> self = post("/v1/me/blocks", as(me), "{\"userId\": \"" + me + "\"}");
        ResponseEntity<String> unknown = post("/v1/me/blocks", as(me), "{\"userId\": \"" + UUID.randomUUID() + "\"}");
        ResponseEntity<String> withdrawn = post("/v1/me/blocks", as(me), "{\"userId\": \"" + gone + "\"}");

        assertThat(self.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(code(self)).isEqualTo("BLOCK_SELF");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code(unknown)).isEqualTo("USER_NOT_FOUND");
        assertThat(withdrawn.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code(withdrawn)).isEqualTo("USER_NOT_FOUND");
        assertThat(get("/v1/me/blocks/preview?userId=" + me, as(me)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get("/v1/me/blocks/preview?userId=" + gone, as(me)).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(me, "/v1/me/blocks").get("items")).isEmpty();
    }

    @Test
    void inEveryTeamWeShareOnlyThePairIsAffected() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        UUID d = personWithPhoto("디");
        Map<UUID, JsonNode> teamsByOwner = new LinkedHashMap<>();
        teamsByOwner.put(c, team(c, "씨 모임"));
        teamsByOwner.put(d, team(d, "디 모임"));
        teamsByOwner.put(a, team(a, "에이 모임"));
        teamsByOwner.forEach((owner, team) -> List.of(a, b, c, d).stream()
                .filter(member -> !member.equals(owner))
                .forEach(member -> joined(member, team)));
        List<JsonNode> teams = List.copyOf(teamsByOwner.values());
        List<String> byC = new ArrayList<>();
        for (JsonNode team : teams) {
            byC.add(teamSchedule(c, idOf(team), "씨 일정"));
        }

        block(a, b);

        for (int i = 0; i < teams.size(); i++) {
            String team = idOf(teams.get(i));
            JsonNode forA = read(a, "/v1/teams/" + team + "/members");
            assertThat(forA).hasSize(4);
            assertPeople("a " + team, forA, seen(b, Seen.BLOCKED_BY_ME));
            assertPeople("b " + team, read(b, "/v1/teams/" + team + "/members"), seen(a, Seen.NAMELESS));
            assertAllPlain("c " + team, read(c, "/v1/teams/" + team + "/members"));
            assertAllPlain("d " + team, read(d, "/v1/teams/" + team + "/members"));
            assertThat(teamScheduleIds(a, team, "UPCOMING")).contains(byC.get(i));
            assertThat(teamScheduleIds(b, team, "UPCOMING")).contains(byC.get(i));
        }
    }
}
