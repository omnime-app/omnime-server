package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>운영자가 숨긴 모임은 그 모임만 없는 것이 된다.</b> 같은 모임장·멤버의 다른 모임은 그대로이고, 풀면 전부 돌아온다. 숨긴 모임은 내 모임 수(무료
 * 3개)에 세지 않는다 — 보이지도 나가지도 못하는 모임이 자리를 차지하면 안 되기 때문이다. 다만 멤버가 남은 숨긴 모임의 모임장은 탈퇴할 수 없다 —
 * 탈퇴하면 풀었을 때 모임장 없는 모임이 남는다.
 */
class TeamHiddenBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private void hide(String operator, JsonNode team) {
        assertThat(asAdmin(operator, HttpMethod.PUT, "/admin/v1/teams/" + idOf(team) + "/hidden", null)
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    private void unhide(String operator, JsonNode team) {
        assertThat(asAdmin(operator, HttpMethod.DELETE, "/admin/v1/teams/" + idOf(team) + "/hidden", null)
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void hidingOneTeamLeavesTheOwnersAndMembersOtherTeamsAlone() throws Exception {
        String operator = operator();
        UUID owner = person("모임장");
        UUID member = person("멤버");
        UUID other = person("다른 모임장");
        JsonNode hidden = team(owner, "숨길 모임");
        JsonNode sameOwner = team(owner, "같은 모임장의 다른 모임");
        JsonNode elsewhere = team(other, "다른 사람의 모임");
        for (JsonNode team : new JsonNode[] {hidden, sameOwner}) {
            joined(member, team);
        }
        joined(member, elsewhere);
        String hiddenSchedule = teamSchedule(owner, idOf(hidden), "숨길 모임 일정");
        String keptSchedule = teamSchedule(owner, idOf(sameOwner), "남을 모임 일정");
        String keptPoll = poll(owner, idOf(sameOwner), "남을 조율").get("id").asText();
        attend(member, hiddenSchedule);
        attend(member, keptSchedule);

        hide(operator, hidden);

        for (UUID viewer : new UUID[] {owner, member}) {
            String teams = read(viewer, "/v1/teams").toString();
            assertThat(teams).doesNotContain(idOf(hidden)).contains(idOf(sameOwner));
            assertThat(status(viewer, "/v1/teams/" + idOf(sameOwner))).isEqualTo(HttpStatus.OK);
            assertThat(status(viewer, "/v1/schedules/" + keptSchedule)).isEqualTo(HttpStatus.OK);
            assertThat(status(viewer, "/v1/time-polls/" + keptPoll)).isEqualTo(HttpStatus.OK);
            assertThat(status(viewer, "/v1/schedules/" + hiddenSchedule)).isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(status(member, "/v1/teams/" + idOf(elsewhere))).isEqualTo(HttpStatus.OK);
        assertThat(resolveInvite(person("새 사람"), sameOwner).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resolveInvite(person("또 새 사람"), hidden).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertAllPlain("members", read(member, "/v1/teams/" + idOf(sameOwner) + "/members"));
    }

    @Test
    void unhidingBringsBackTheTeamItsSchedulesPollsAndInvite() throws Exception {
        String operator = operator();
        UUID owner = person("모임장");
        UUID member = person("멤버");
        JsonNode team = team(owner, "숨겼다 풀 모임");
        joined(member, team);
        String schedule = teamSchedule(owner, idOf(team), "일정");
        String pollId = poll(owner, idOf(team), "조율").get("id").asText();
        hide(operator, team);
        assertThat(status(member, "/v1/time-polls/" + pollId)).isEqualTo(HttpStatus.NOT_FOUND);

        unhide(operator, team);

        assertThat(status(member, "/v1/teams/" + idOf(team))).isEqualTo(HttpStatus.OK);
        assertThat(status(member, "/v1/schedules/" + schedule)).isEqualTo(HttpStatus.OK);
        assertThat(status(member, "/v1/time-polls/" + pollId)).isEqualTo(HttpStatus.OK);
        assertThat(teamScheduleIds(member, idOf(team), "UPCOMING")).contains(schedule);
        assertThat(read(member, "/v1/teams/" + idOf(team) + "/members")).hasSize(2);
        assertThat(resolveInvite(person("새 사람"), team).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aHiddenTeamDoesNotTakeOneOfTheFreeTeamSlots() throws Exception {
        String operator = operator();
        UUID owner = person("모임장");
        UUID member = person("멤버");
        JsonNode hidden = team(owner, "숨길 모임");
        joined(member, hidden);
        team(owner, "둘째 모임");
        team(owner, "셋째 모임");
        team(owner, "넷째 모임");
        team(owner, "다섯째 모임");
        JsonNode memberTwo = team(member, "멤버의 둘째");
        JsonNode memberThree = team(member, "멤버의 셋째");
        team(member, "멤버의 넷째");
        team(member, "멤버의 다섯째");
        ResponseEntity<String> full = post(
                "/v1/teams", as(owner), "{\"name\": \"여섯째 모임\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}");
        assertThat(full.getStatusCode()).as("숨기기 전에는 다섯이 다 찼다").isEqualTo(HttpStatus.PAYMENT_REQUIRED);

        hide(operator, hidden);

        team(owner, "숨긴 뒤 여섯째 모임");
        JsonNode fresh = team(person("다른 모임장"), "새로 들어갈 모임");
        joined(member, fresh);
        assertThat(memberTwo).isNotNull();
        assertThat(memberThree).isNotNull();
    }

    @Test
    void theOwnerOfAHiddenTeamWithMembersCannotWithdrawButItsMembersCan() throws Exception {
        String operator = operator();
        UUID owner = person("모임장");
        UUID member = person("멤버");
        JsonNode team = team(owner, "숨길 모임");
        joined(member, team);

        hide(operator, team);

        ResponseEntity<String> refused = delete("/v1/me", as(owner));
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(refused)).isEqualTo("WITHDRAWAL_BLOCKED_BY_TEAMS");
        assertThat(json.readTree(refused.getBody()).at("/details/0/teamId").asText())
                .isEqualTo(idOf(team));
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM users WHERE id = ?", Object.class, owner))
                .isNull();
        assertThat(delete("/v1/me", as(member)).getStatusCode().is2xxSuccessful())
                .as("멤버는 숨긴 모임에서 나갈 길이 없고, 떠나도 남는 모임이 망가지지 않는다")
                .isTrue();
    }

    @Test
    void theLoneOwnerOfAHiddenTeamCanWithdraw() throws Exception {
        String operator = operator();
        UUID owner = person("혼자인 모임장");
        JsonNode team = team(owner, "혼자 숨긴 모임");

        hide(operator, team);

        assertThat(delete("/v1/me", as(owner)).getStatusCode().is2xxSuccessful())
                .isTrue();
    }
}
