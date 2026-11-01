package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * <b>금칙어는 남에게 보이는 글에서만, 진짜로 들어 있을 때만 막는다.</b> 띄어 쓴 평범한 제목은 낱말 경계를 넘어 걸리지 않고, 나만 보는 개인 일정
 * 제목은 보지 않는다. 운영 콘솔에서 넣고 빼면 이 서버에서는 곧바로 따른다.
 */
class BannedWordBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private ResponseEntity<String> createTeam(UUID owner, String name) {
        return post(
                "/v1/teams",
                as(owner),
                "{\"name\": \"" + name + "\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}");
    }

    private ResponseEntity<String> createTeamSchedule(UUID creator, String team, String title) {
        java.time.OffsetDateTime start = inDays(2);
        return post(
                "/v1/teams/" + team + "/schedules",
                as(creator),
                "{\"title\": \"" + title + "\", \"startAt\": \"" + start + "\", \"endAt\": \"" + start.plusHours(1)
                        + "\", \"timezone\": \"Asia/Seoul\", \"categoryType\": \"PLAIN\"}");
    }

    @Test
    void ordinarySpacedOutTitlesAreNotMistakenForBannedWords() throws Exception {
        UUID owner = person("모임장");
        JsonNode team = team(owner, "한강 간식 모임");

        for (String title : new String[] {"오후 5시 발표", "10시 벌초", "세 시 발레 수업", "this hit list", "빈 병 신고하기"}) {
            ResponseEntity<String> created = createTeamSchedule(owner, idOf(team), title);
            assertThat(created.getStatusCode())
                    .as(title + " " + created.getBody())
                    .isEqualTo(HttpStatus.CREATED);
        }
        ResponseEntity<String> spaced = createTeamSchedule(owner, idOf(team), "시 발 모임");
        assertThat(spaced.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(code(spaced)).isEqualTo("CONTENT_NOT_ALLOWED");
        assertThat(json.readTree(spaced.getBody()).at("/details/0/field").asText())
                .isEqualTo("title");
    }

    @Test
    void aPrivateTitleIsNotCheckedUntilItIsShared() throws Exception {
        UUID owner = person("주인");

        String mine = personalSchedule(owner, "시발 마감");

        ResponseEntity<String> link = post("/v1/schedules/" + mine + "/share-links", as(owner), "{}");
        assertThat(link.getStatusCode()).as("남에게 보이게 되는 순간 본다").isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(code(link)).isEqualTo("CONTENT_NOT_ALLOWED");
        assertThat(send(owner, HttpMethod.PATCH, "/v1/schedules/" + mine, "{\"title\": \"시발 마감 2\"}")
                        .getStatusCode())
                .as("공유하지 않은 내 일정은 고쳐도 보지 않는다")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void wordsAddedAndRemovedInTheConsoleApplyAtOnce() throws Exception {
        String operator = operator();
        UUID owner = person("모임장");
        String word = "금칙" + UUID.randomUUID().toString().substring(0, 4);

        assertThat(createTeam(owner, word + " 모임").getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TeamCleanup.delete(jdbc, "id IN (SELECT team_id FROM team_members WHERE user_id = ?)", owner);
        ResponseEntity<String> added = asAdmin(
                operator, HttpMethod.POST, "/admin/v1/banned-words", "{\"words\": [{\"word\": \"" + word + "\"}]}");
        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = json.readTree(added.getBody()).at("/added/0/id").asText();

        assertThat(createTeam(owner, word + " 모임").getStatusCode())
                .as("넣자마자 막는다")
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(createTeam(owner, word.substring(0, 2) + " " + word.substring(2) + "x 모임")
                        .getStatusCode())
                .as("띄어 쓴 다른 말은 막지 않는다")
                .isEqualTo(HttpStatus.CREATED);

        assertThat(asAdmin(operator, HttpMethod.DELETE, "/admin/v1/banned-words/" + id, null)
                        .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(createTeam(owner, word + " 모임").getStatusCode())
                .as("빼자마자 풀린다")
                .isEqualTo(HttpStatus.CREATED);
        jdbc.update("DELETE FROM banned_words WHERE id = ?::uuid", id);
        TeamCleanup.delete(jdbc, "id IN (SELECT team_id FROM team_members WHERE user_id = ?)", owner);
    }
}
