package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * <b>모임에 남아 있으면 탈퇴할 수 없다.</b> 실제 HTTP · 실제 Postgres · 실제 Redis로 모임을 만들고 들어간 뒤 탈퇴를 두드린다 —
 * 막히면 아무것도 바뀌지 않고, 나간 뒤에는 탈퇴된다. 혼자 남은 모임장이 나가 삭제 대기가 된 모임은 막지 않고, 기다리던 가입 신청은
 * 탈퇴하면 취소된다.
 */
class TeamWithdrawalE2ETest extends WithdrawE2ESupport {

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?::uuid", team));
        users.forEach(this::purge);
    }

    @Test
    void blocksWithdrawalUntilTheMemberLeavesAndTheOwnerLetsTheTeamGo() throws Exception {
        UUID owner = user();
        UUID friend = user();
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(accessTokenFor(owner)),
                        "{\"name\": \"주말 등산\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .getBody());
        String team = created.at("/team/id").asText();
        teams.add(team);
        assertThat(join(friend, created).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> blocked = delete("/v1/me", bearer(accessTokenFor(friend)));

        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode body = json.readTree(blocked.getBody());
        assertThat(body.get("code").asText()).isEqualTo("WITHDRAWAL_BLOCKED_BY_TEAMS");
        assertThat(body.at("/details/0/teamId").asText()).isEqualTo(team);
        assertThat(body.at("/details/0/name").asText()).isEqualTo("주말 등산");
        assertThat(body.at("/details/0/role").asText()).isEqualTo("MEMBER");
        assertThat(body.at("/details/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(body.at("/details/0/memberCount").asInt()).isEqualTo(2);
        assertThat(deletedAt(friend)).as("막히면 탈퇴 표시를 남기지 않는다").isNull();

        assertThat(post("/v1/teams/" + team + "/leave", bearer(accessTokenFor(friend)), "{}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(delete("/v1/me", bearer(accessTokenFor(friend))).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(deletedAt(friend)).isNotNull();

        ResponseEntity<String> ownerBlocked = delete("/v1/me", bearer(accessTokenFor(owner)));
        assertThat(ownerBlocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(ownerBlocked.getBody()).at("/details/0/role").asText())
                .isEqualTo("OWNER");

        assertThat(json.readTree(post("/v1/teams/" + team + "/leave", bearer(accessTokenFor(owner)), "{}")
                                .getBody())
                        .get("teamDeleted")
                        .asBoolean())
                .as("혼자 남은 모임장이 나가면 삭제 대기다")
                .isTrue();
        assertThat(delete("/v1/me", bearer(accessTokenFor(owner))).getStatusCode())
                .as("삭제 대기 중인 모임은 탈퇴를 막지 않는다")
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void cancelsTheWaitingJoinRequestOnWithdrawal() throws Exception {
        UUID owner = user();
        UUID applicant = user();
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(accessTokenFor(owner)),
                        "{\"name\": \"제주 여행\", \"color\": \"#FF8A00\", \"joinPolicy\": \"APPROVAL\"}")
                .getBody());
        teams.add(created.at("/team/id").asText());
        assertThat(json.readTree(join(applicant, created).getBody())
                        .get("outcome")
                        .asText())
                .isEqualTo("REQUESTED");

        assertThat(delete("/v1/me", bearer(accessTokenFor(applicant))).getStatusCode())
                .as("가입 신청은 탈퇴를 막지 않는다")
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_join_requests WHERE user_id = ?", String.class, applicant))
                .containsExactly("CANCELED");
    }

    private ResponseEntity<String> join(UUID userId, JsonNode created) {
        String url = created.at("/invite/url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        return post("/v1/team-invites/join", bearer(accessTokenFor(userId)), "{\"token\": \"" + token + "\"}");
    }

    private UUID user() {
        UUID id = newUser();
        users.add(id);
        return id;
    }

    private Object deletedAt(UUID userId) {
        return jdbc.queryForObject("SELECT deleted_at FROM users WHERE id = ?", Object.class, userId);
    }
}
