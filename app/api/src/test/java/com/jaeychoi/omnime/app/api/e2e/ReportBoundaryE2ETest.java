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
 * <b>볼 수 있었던 사람은 신고할 수 있다 — "없는 대상"으로 막히지 않는다.</b> 멤버·가입 신청자·초대 미리보기(링크·코드)·공유 일정의 참여자·
 * 묻지 않은 조율을 보는 멤버·차단한 사람과 차단당한 사람. 같은 대상의 거듭된 신고는 24시간 안이면 한 줄로 묶이고, 넘으면 새 줄이다. 운영자가 이미
 * 처리한 신고에는 묶지 않는다.
 */
class ReportBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private ResponseEntity<String> report(UUID reporter, String type, Object targetId, String extra) {
        return post(
                "/v1/reports",
                as(reporter),
                "{\"targetType\": \"" + type + "\", \"targetId\": \"" + targetId + "\", \"reason\": \"SPAM\"" + extra
                        + "}");
    }

    private void accepted(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void aWaitingApplicantCanReportTheTeamAndItsOwnerWithoutAnInvite() throws Exception {
        UUID owner = person("모임장");
        UUID applicant = person("신청자");
        JsonNode team = team(owner, "승인 모임", "APPROVAL");
        join(applicant, team);

        accepted(report(applicant, "TEAM", idOf(team), ""));
        accepted(report(applicant, "USER", owner, ""));
    }

    @Test
    void someoneLookingAtTheInviteByCodeCanReportTheTeamAndItsOwner() throws Exception {
        UUID owner = person("모임장");
        UUID visitor = person("방문자");
        JsonNode team = team(owner, "코드 모임");
        String code = ", \"inviteCode\": \"" + team.at("/invite/code").asText() + "\"";

        accepted(report(visitor, "TEAM", idOf(team), code));
        accepted(report(visitor, "USER", owner, code));
    }

    @Test
    void aSharedScheduleParticipantCanReportTheScheduleAndItsOwner() throws Exception {
        UUID owner = person("주인");
        UUID guest = person("손님");
        String schedule = personalSchedule(owner, "공유 일정");
        acceptLink(guest, shareLink(owner, schedule));

        accepted(report(guest, "TEAM_SCHEDULE", schedule, ""));
        accepted(report(guest, "USER", owner, ""));
        assertThat(code(report(owner, "TEAM_SCHEDULE", schedule, ""))).isEqualTo("REPORT_TARGET_OWN");
    }

    @Test
    void aMemberCanReportScheduleAndPollTheyWereNotAskedTo() throws Exception {
        UUID owner = person("모임장");
        UUID asked = person("물어본 사람");
        UUID notAsked = person("안 물어본 사람");
        JsonNode team = team(owner, "모임");
        joined(asked, team);
        joined(notAsked, team);
        String schedule = teamSchedule(
                owner,
                idOf(team),
                "골라 묻는 일정",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + asked + "\"], \"applyOpen\": true");
        String pollId = poll(
                        owner,
                        idOf(team),
                        "골라 묻는 조율",
                        ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + asked + "\"]")
                .get("id")
                .asText();

        accepted(report(notAsked, "TEAM_SCHEDULE", schedule, ""));
        accepted(report(notAsked, "TIME_POLL", pollId, ""));
        assertThat(code(report(owner, "TIME_POLL", pollId, ""))).isEqualTo("REPORT_TARGET_OWN");
        assertThat(code(report(owner, "TEAM", idOf(team), ""))).isEqualTo("REPORT_TARGET_OWN");
    }

    @Test
    void blockingAndKickingFirstStillLetsBothSidesReport() throws Exception {
        UUID a = person("에이");
        UUID b = person("비");
        JsonNode team = team(a, "에이 모임");
        joined(b, team);

        block(a, b, ", \"kickFromTeamIds\": [\"" + idOf(team) + "\"]");

        accepted(report(a, "USER", b, ""));
        accepted(report(b, "USER", a, ""));
    }

    @Test
    void repeatsWithinADayMergeEvenWithAnotherReasonAndAfterADayStartOver() throws Exception {
        UUID owner = person("모임장");
        UUID member = person("멤버");
        JsonNode team = team(owner, "모임");
        joined(member, team);
        String first = json.readTree(report(member, "TEAM", idOf(team), "").getBody())
                .get("reportId")
                .asText();

        ResponseEntity<String> otherReason = post(
                "/v1/reports",
                as(member),
                "{\"targetType\": \"TEAM\", \"targetId\": \"" + idOf(team) + "\", \"reason\": \"HARASSMENT\"}");
        assertThat(otherReason.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(otherReason.getBody()).get("reportId").asText())
                .isEqualTo(first);

        age(first, Duration.ofHours(23).plusMinutes(59));
        ResponseEntity<String> stillWithin = report(member, "TEAM", idOf(team), "");
        assertThat(stillWithin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(stillWithin.getBody()).get("merged").asBoolean())
                .isTrue();

        age(first, Duration.ofHours(24).plusMinutes(1));
        ResponseEntity<String> later = report(member, "TEAM", idOf(team), "");
        assertThat(later.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(json.readTree(later.getBody()).get("merged").asBoolean()).isFalse();
        assertThat(json.readTree(later.getBody()).get("reportId").asText()).isNotEqualTo(first);
    }

    @Test
    void aRepeatAfterTheOperatorClosedTheFirstIsANewReport() throws Exception {
        UUID owner = person("모임장");
        UUID member = person("멤버");
        JsonNode team = team(owner, "모임");
        joined(member, team);
        String first = json.readTree(report(member, "TEAM", idOf(team), "").getBody())
                .get("reportId")
                .asText();
        assertThat(asAdmin(
                                operator(),
                                HttpMethod.POST,
                                "/admin/v1/reports/" + first + "/resolve",
                                "{\"action\": \"NONE\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<String> again = report(member, "TEAM", idOf(team), "");

        assertThat(again.getStatusCode()).as("처리한 뒤 다시 신고하면 신고함에 새로 올라야 한다").isEqualTo(HttpStatus.CREATED);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM reports WHERE target_id = ?::uuid AND status = 'PENDING'",
                        Long.class,
                        idOf(team)))
                .isEqualTo(1);
    }

    private void age(String reportId, Duration by) {
        jdbc.update(
                "UPDATE reports SET created_at = ? WHERE id = ?::uuid",
                OffsetDateTime.now(ZoneOffset.UTC).minus(by),
                reportId);
    }
}
