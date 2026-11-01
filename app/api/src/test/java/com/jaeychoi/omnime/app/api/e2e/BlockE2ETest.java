package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * <b>차단은 앞으로의 일정을 서로 보이지 않게 하고, 함께 확정한 일정은 고른 것만 정리한다.</b> 실제 HTTP · 실제 Postgres · 실제 Redis로
 * 모임과 모임 일정을 만든 뒤 차단을 두드린다 — 확인 시트(S1·S2·M1), 고른 것만 정리(B6), 묻지 않는 정리(S1′), 이름 가림(M3·S3), 상세의
 * 404(N3), 새 일정의 대상 빼기(S5), 초대 링크(L1·L3), 알림 없음(N1·P5), 풀기(U1).
 */
class BlockE2ETest extends WithdrawE2ESupport {

    private static final OffsetDateTime TOMORROW = OffsetDateTime.now(ZoneOffset.UTC)
            .plusDays(2)
            .withHour(10)
            .withMinute(0)
            .withSecond(0)
            .withNano(0);

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();

    @Autowired
    private RecordingPushGateway pushes;

    @AfterEach
    void cleanUp() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?::uuid", team));
        users.forEach(this::purge);
    }

    @Test
    void blockingSeparatesUpcomingSchedulesAndHidesNamesWithoutTellingTheOtherPerson() throws Exception {
        UUID me = user();
        UUID them = user();
        UUID third = user();
        JsonNode created = createTeam(me, "주말 등산");
        String team = created.at("/team/id").asText();
        assertThat(join(them, created).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(join(third, created).getStatusCode()).isEqualTo(HttpStatus.OK);

        String theirsJoined = teamSchedule(them, team, "북한산");
        String theirsPending = teamSchedule(them, team, "둘레길");
        String mine = teamSchedule(me, team, "저녁 모임");
        answer(me, theirsJoined);
        answer(them, mine);

        JsonNode preview = json.readTree(
                get("/v1/me/blocks/preview?userId=" + them, bearer(token(me))).getBody());
        assertThat(preview.at("/teamsToKickFrom/0/teamId").asText()).isEqualTo(team);
        assertThat(preview.get("teamsToLeave")).isEmpty();
        assertThat(ids(preview.get("theirEvents"))).containsExactly(theirsJoined);
        assertThat(ids(preview.get("myEvents"))).containsExactly(mine);
        assertThat(preview.at("/theirEvents/0/remainingCount").asInt()).isEqualTo(1);
        assertThat(preview.at("/theirEvents/0/recurrence").asText())
                .as("한 번뿐인 일정")
                .isEqualTo("NONE");
        assertThat(preview.at("/theirEvents/0/recurrenceEndAt").isNull()).isTrue();
        assertThat(preview.at("/theirEvents/0/recurrenceWeekdays")).isEmpty();
        assertThat(preview.at("/theirEvents/0/team/name").asText()).isEqualTo("주말 등산");
        pushes.clear();

        ResponseEntity<String> blocked = post(
                "/v1/me/blocks",
                bearer(token(me)),
                "{\"userId\": \"" + them + "\", \"cancelAttendanceEventIds\": [\"" + theirsJoined + "\"]}");

        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(get("/v1/schedules/" + theirsJoined, bearer(token(me))).getStatusCode())
                .as("참석을 취소한 상대 일정은 지운 일정처럼 404")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/schedules/" + theirsPending, bearer(token(me))).getStatusCode())
                .as("참석하지 않은 상대 일정도 보이지 않는다(S1′·N3)")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_schedule_requests WHERE schedule_id = ?::uuid AND user_id = ?",
                        String.class,
                        theirsPending,
                        me))
                .containsExactly("CANCELED");
        assertThat(get("/v1/schedules/" + mine, bearer(token(them))).getStatusCode())
                .as("고르지 않은 내 일정은 그대로 남아 상대에게도 보인다(B6)")
                .isEqualTo(HttpStatus.OK);
        JsonNode listed = json.readTree(
                get("/v1/teams/" + team + "/schedules", bearer(token(me))).getBody());
        assertThat(ids(listed.get("content"), "id")).containsExactly(mine);
        assertThat(pushes.deliveriesTo(them)).as("상대에게는 아무것도 가지 않는다(N1·P5)").isEmpty();

        JsonNode myView = json.readTree(
                get("/v1/teams/" + team + "/members", bearer(token(me))).getBody());
        JsonNode theirRow = row(myView, them);
        assertThat(theirRow.get("blocked").asBoolean()).isTrue();
        assertThat(theirRow.get("name").isNull()).isTrue();
        assertThat(row(myView, third).get("name").isNull()).isFalse();
        JsonNode theirView = json.readTree(
                get("/v1/teams/" + team + "/members", bearer(token(them))).getBody());
        assertThat(row(theirView, me).get("blocked").asBoolean())
                .as("차단당한 쪽에는 차단 표시가 없다")
                .isFalse();
        assertThat(row(theirView, me).get("name").isNull()).isTrue();
        assertThat(theirView).hasSize(3);

        String afterBlock = teamSchedule(me, team, "회식");
        assertThat(jdbc.queryForList(
                        "SELECT user_id FROM team_schedule_requests WHERE schedule_id = ?::uuid",
                        UUID.class,
                        afterBlock))
                .as("새 일정은 차단 관계인 멤버에게 처음부터 가지 않는다(S5)")
                .containsExactly(third);

        JsonNode list = json.readTree(get("/v1/me/blocks", bearer(token(me))).getBody());
        assertThat(list.at("/items/0/userId").asText()).isEqualTo(them.toString());
        assertThat(get("/v1/me/blocks", bearer(token(them))).getBody()).contains("\"items\":[]");

        assertThat(delete("/v1/me/blocks/" + them, bearer(token(me))).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(get("/v1/schedules/" + theirsPending, bearer(token(me))).getStatusCode())
                .as("풀면 앞으로의 일정이 다시 보인다 — 닫힌 요청은 되돌리지 않는다(U1)")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void inviteLinksHideMyTeamFromThemAndTellMeTheirOwnerIsBlocked() throws Exception {
        UUID me = user();
        UUID them = user();
        UUID third = user();
        JsonNode mine = createTeam(me, "내 모임");
        JsonNode theirs = createTeam(them, "상대 모임");
        JsonNode thirdParty = createTeam(third, "제3자 모임");
        post("/v1/me/blocks", bearer(token(me)), "{\"userId\": \"" + them + "\"}");

        ResponseEntity<String> hidden = resolve(them, mine);
        assertThat(hidden.getStatusCode()).as("L1 — 없는 초대와 같다").isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(hidden.getBody()).get("code").asText()).isEqualTo("TEAM_INVITE_NOT_FOUND");
        assertThat(hidden.getBody()).doesNotContain("내 모임");

        JsonNode told = json.readTree(resolve(me, theirs).getBody());
        assertThat(told.get("blockedReason").asText()).isEqualTo("TEAM_OWNER_BLOCKED");
        ResponseEntity<String> refused = join(me, theirs);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json.readTree(refused.getBody()).get("code").asText()).isEqualTo("TEAM_OWNER_BLOCKED");

        assertThat(join(them, thirdParty).getStatusCode())
                .as("L2 — 제3자 모임은 막지 않는다")
                .isEqualTo(HttpStatus.OK);
        assertThat(join(me, thirdParty).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void refusesChoicesThatWereNotOfferedAndBlockingYourself() throws Exception {
        UUID me = user();
        UUID them = user();

        ResponseEntity<String> self = post("/v1/me/blocks", bearer(token(me)), "{\"userId\": \"" + me + "\"}");
        ResponseEntity<String> stranger = post(
                "/v1/me/blocks",
                bearer(token(me)),
                "{\"userId\": \"" + them + "\", \"kickFromTeamIds\": [\"" + UUID.randomUUID() + "\"]}");

        assertThat(json.readTree(self.getBody()).get("code").asText()).isEqualTo("BLOCK_SELF");
        assertThat(json.readTree(stranger.getBody()).get("code").asText()).isEqualTo("BLOCK_CHOICE_INVALID");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_blocks WHERE blocker_id = ?", Long.class, me))
                .isZero();
    }

    private JsonNode createTeam(UUID owner, String name) throws Exception {
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(token(owner)),
                        "{\"name\": \"" + name + "\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .getBody());
        teams.add(created.at("/team/id").asText());
        return created;
    }

    private String teamSchedule(UUID creator, String team, String title) throws Exception {
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/schedules",
                bearer(token(creator)),
                "{\"title\": \"" + title + "\", \"startAt\": \"" + TOMORROW + "\", \"endAt\": \""
                        + TOMORROW.plusHours(2) + "\", \"timezone\": \"Asia/Seoul\", \"categoryType\": \"PLAIN\"}");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("id").asText();
    }

    private void answer(UUID userId, String scheduleId) {
        HttpHeaders headers = bearer(token(userId));
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> answered = http.exchange(
                "/v1/schedules/" + scheduleId + "/team/answer",
                HttpMethod.PUT,
                new HttpEntity<>("{\"answer\": \"JOIN\"}", headers),
                String.class);
        assertThat(answered.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> join(UUID userId, JsonNode created) {
        return post("/v1/team-invites/join", bearer(token(userId)), "{\"token\": \"" + tokenOf(created) + "\"}");
    }

    private ResponseEntity<String> resolve(UUID userId, JsonNode created) {
        return post("/v1/team-invites/resolve", bearer(token(userId)), "{\"token\": \"" + tokenOf(created) + "\"}");
    }

    private static String tokenOf(JsonNode created) {
        String url = created.at("/invite/url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private static List<String> ids(JsonNode rows) {
        return ids(rows, "scheduleId");
    }

    private static List<String> ids(JsonNode rows, String field) {
        List<String> found = new ArrayList<>();
        rows.forEach(row -> found.add(row.get(field).asText()));
        return found;
    }

    private static JsonNode row(JsonNode members, UUID userId) {
        for (JsonNode member : members) {
            if (member.get("userId").asText().equals(userId.toString())) {
                return member;
            }
        }
        throw new AssertionError("no row for " + userId);
    }

    private String token(UUID userId) {
        return accessTokenFor(userId);
    }

    private UUID user() {
        UUID id = newUser();
        users.add(id);
        return id;
    }
}
