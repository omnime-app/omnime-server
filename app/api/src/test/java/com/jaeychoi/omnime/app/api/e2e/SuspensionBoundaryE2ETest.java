package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>정지는 그 사람의 요청만 막는다.</b> 풀리는 때가 지난 정지는 정지가 아니고, 정지된 사람이 남긴 것은 다른 사람에게 평소처럼 보이며 차단된 사람처럼
 * 보이지도 않는다. 계정을 지우고, 로그아웃하고, 문의하는 길은 정지 중에도 열려 있다.
 */
class SuspensionBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private void suspend(UUID userId, OffsetDateTime until) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime at = until != null && until.isBefore(now) ? until.minusDays(1) : now.minusMinutes(1);
        jdbc.update(
                "UPDATE users SET suspended_at = ?, suspended_until = ?, suspension_reason = '시험' WHERE id = ?",
                at,
                until,
                userId);
    }

    @Test
    void aSuspensionWhoseEndHasPassedDoesNotBlockAnything() throws Exception {
        UUID user = person("지난 정지");
        UUID owner = person("모임장");
        JsonNode team = team(owner, "정지 모임");
        joined(user, team);
        suspend(user, OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));

        assertThat(status(user, "/v1/teams")).isEqualTo(HttpStatus.OK);
        teamSchedule(owner, idOf(team), "새 일정");
        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(user).isEmpty());
    }

    @Test
    void anIndefiniteSuspensionBlocksEverythingButTheWaysOut() throws Exception {
        UUID user = person("정지된 사람");
        suspend(user, null);

        ResponseEntity<String> locked = get("/v1/teams", as(user));
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code(locked)).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(json.readTree(locked.getBody())
                        .at("/details/0/suspendedUntil")
                        .isNull())
                .isTrue();
        for (String path : new String[] {"/v1/me", "/v1/me/blocks", "/v1/me/sharing"}) {
            assertThat(status(user, path)).as(path).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(post("/v1/reports", as(user), "{}").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> inquiry = post(
                "/v1/inquiries",
                as(user),
                "{\"category\": \"ACCOUNT\", \"title\": \"정지 문의\", \"content\": \"왜 막혔나요\","
                        + " \"contactEmail\": \"me@omnime.test\"}");
        assertThat(inquiry.getStatusCode()).as(inquiry.getBody()).isEqualTo(HttpStatus.CREATED);
        assertThat(send(user, HttpMethod.DELETE, "/v1/me/device-tokens", "{\"provider\": \"APNS\", \"token\": \"abc\"}")
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        assertThat(delete("/v1/me", as(user)).getStatusCode().is2xxSuccessful())
                .as("계정을 지울 길은 열려 있다")
                .isTrue();
    }

    @Test
    void aSuspendedPersonsTeamContentStaysVisibleAndUnmarked() throws Exception {
        UUID suspended = personWithPhoto("정지된 사람");
        UUID owner = personWithPhoto("모임장");
        UUID member = personWithPhoto("멤버");
        JsonNode team = team(owner, "정지 모임");
        joined(suspended, team);
        joined(member, team);
        String bySuspended = teamSchedule(suspended, idOf(team), "정지된 사람의 일정");
        attend(member, bySuspended);
        String pollId = poll(suspended, idOf(team), "정지된 사람의 조율").get("id").asText();

        suspend(suspended, OffsetDateTime.now(ZoneOffset.UTC).plusDays(7));

        assertThat(status(suspended, "/v1/teams")).isEqualTo(HttpStatus.FORBIDDEN);
        for (UUID viewer : new UUID[] {owner, member}) {
            assertAllPlain("members", read(viewer, "/v1/teams/" + idOf(team) + "/members"));
            assertAllPlain("row", teamScheduleRow(viewer, idOf(team), bySuspended));
            assertThat(status(viewer, "/v1/schedules/" + bySuspended)).isEqualTo(HttpStatus.OK);
            assertThat(status(viewer, "/v1/time-polls/" + pollId)).isEqualTo(HttpStatus.OK);
            assertAllPlain("polls", read(viewer, "/v1/teams/" + idOf(team) + "/time-polls"));
        }
    }

    @Test
    void pushesSkipOnlyTheSuspendedPersonAndResumeWhenLifted() throws Exception {
        UUID suspended = person("정지된 사람");
        UUID other = person("다른 사람");
        UUID owner = person("모임장");
        JsonNode team = team(owner, "알림 모임");
        joined(suspended, team);
        joined(other, team);
        suspend(suspended, null);

        teamSchedule(owner, idOf(team), "정지 중 일정");

        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(other).isEmpty());
        awaitStaysFalse(
                Duration.ofMillis(500), () -> !pushes.deliveriesTo(suspended).isEmpty());

        ResponseEntity<String> lifted =
                asAdmin(operator(), HttpMethod.DELETE, "/admin/v1/users/" + suspended + "/suspension", null);
        assertThat(lifted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(status(suspended, "/v1/teams")).isEqualTo(HttpStatus.OK);
        teamSchedule(owner, idOf(team), "푼 뒤 일정");
        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(suspended).isEmpty());
    }
}
