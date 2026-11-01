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
 * <b>볼 수 있는 남의 것만 신고하고, 같은 대상은 하루에 한 번으로 센다.</b> 실제 HTTP · 실제 Postgres로 모임을 만들고 멤버·모르는 사람·초대
 * 미리보기를 연 사람이 신고를 두드린다.
 */
class ReportE2ETest extends WithdrawE2ESupport {

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?::uuid", team));
        users.forEach(this::purge);
    }

    @Test
    void aMemberReportsTheTeamOnceADayAndCannotReportTheirOwn() throws Exception {
        UUID owner = user();
        UUID member = user();
        UUID stranger = user();
        JsonNode created = createTeam(owner);
        String team = created.at("/team/id").asText();
        post("/v1/team-invites/join", bearer(accessTokenFor(member)), "{\"token\": \"" + tokenOf(created) + "\"}");

        ResponseEntity<String> first = report(member, "TEAM", team, "SPAM", null);
        ResponseEntity<String> again = report(member, "TEAM", team, "HARASSMENT", null);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(again.getBody()).get("merged").asBoolean()).isTrue();
        assertThat(json.readTree(again.getBody()).get("reportId").asText())
                .isEqualTo(json.readTree(first.getBody()).get("reportId").asText());
        assertThat(jdbc.queryForObject(
                        "SELECT subject_user_id FROM reports WHERE target_id = ?::uuid", UUID.class, team))
                .as("모임 신고의 책임자는 모임장이다")
                .isEqualTo(owner);
        assertThat(code(report(owner, "TEAM", team, "SPAM", null))).isEqualTo("REPORT_TARGET_OWN");
        assertThat(code(report(stranger, "TEAM", team, "SPAM", null))).isEqualTo("REPORT_TARGET_NOT_FOUND");
        assertThat(code(report(member, "USER", member.toString(), "SPAM", null)))
                .isEqualTo("REPORT_TARGET_OWN");
    }

    @Test
    void someoneLookingAtTheInviteCanReportTheTeamAndItsOwner() throws Exception {
        UUID owner = user();
        UUID visitor = user();
        JsonNode created = createTeam(owner);
        String team = created.at("/team/id").asText();

        assertThat(code(report(visitor, "USER", owner.toString(), "IMPERSONATION", null)))
                .isEqualTo("REPORT_TARGET_NOT_FOUND");
        assertThat(report(visitor, "TEAM", team, "SEXUAL_OR_OFFENSIVE", tokenOf(created))
                        .getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(report(visitor, "USER", owner.toString(), "IMPERSONATION", tokenOf(created))
                        .getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void theOwnerIdFromThePreviewIsReportableWithTheSameLinkOrCode() throws Exception {
        UUID owner = user();
        UUID byLink = user();
        UUID byCode = user();
        JsonNode created = createTeam(owner);
        String code = created.at("/invite/code").asText();

        JsonNode preview = json.readTree(post(
                        "/v1/team-invites/resolve",
                        bearer(accessTokenFor(byLink)),
                        "{\"token\": \"" + tokenOf(created) + "\"}")
                .getBody());
        String ownerId = preview.get("ownerId").asText();

        assertThat(ownerId).isEqualTo(owner.toString());
        assertThat(report(byLink, "USER", ownerId, "IMPERSONATION", tokenOf(created))
                        .getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        ResponseEntity<String> withCode = post(
                "/v1/reports",
                bearer(accessTokenFor(byCode)),
                "{\"targetType\": \"USER\", \"targetId\": \"" + ownerId
                        + "\", \"reason\": \"HARASSMENT\", \"inviteCode\": \"" + code + "\"}");
        assertThat(withCode.getStatusCode()).as(withCode.getBody()).isEqualTo(HttpStatus.CREATED);
        assertThat(code(report(byCode, "USER", user().toString(), "SPAM", tokenOf(created))))
                .as("초대는 그 모임장만 보여 준다 — 다른 사람의 신고 증거가 되지 않는다")
                .isEqualTo("REPORT_TARGET_NOT_FOUND");
    }

    @Test
    void teammatesCanReportEachOther() throws Exception {
        UUID owner = user();
        UUID member = user();
        JsonNode created = createTeam(owner);
        post("/v1/team-invites/join", bearer(accessTokenFor(member)), "{\"token\": \"" + tokenOf(created) + "\"}");

        assertThat(report(owner, "USER", member.toString(), "HARASSMENT", null).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(code(report(owner, "TIME_POLL", UUID.randomUUID().toString(), "OTHER", null)))
                .isEqualTo("REPORT_TARGET_NOT_FOUND");
    }

    private ResponseEntity<String> report(UUID reporter, String type, String targetId, String reason, String token) {
        String invite = token == null ? "" : ", \"inviteToken\": \"" + token + "\"";
        return post(
                "/v1/reports",
                bearer(accessTokenFor(reporter)),
                "{\"targetType\": \"" + type + "\", \"targetId\": \"" + targetId + "\", \"reason\": \"" + reason + "\""
                        + invite + "}");
    }

    private String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).get("code").asText();
    }

    private JsonNode createTeam(UUID owner) throws Exception {
        JsonNode created = json.readTree(post(
                        "/v1/teams",
                        bearer(accessTokenFor(owner)),
                        "{\"name\": \"신고 모임\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .getBody());
        teams.add(created.at("/team/id").asText());
        return created;
    }

    private static String tokenOf(JsonNode created) {
        String url = created.at("/invite/url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private UUID user() {
        UUID id = newUser();
        users.add(id);
        return id;
    }
}
