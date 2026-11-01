package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 수정 기록을 실제 HTTP와 Postgres로 본다(기획 2026-10-09) — 공유 일정에서 소유자·편집자의 수정이 새것부터 쌓이고 체크는 남지 않는 것, 모임 일정은
 * 만든 사람·참여자만 읽고 참여 요청만 받은 사람·보기만 하는 모임장은 403인 것, 일정을 지우면 기록도 지워지는 것.
 */
class ScheduleEditHistoryE2ETest extends BlockBoundaryE2ESupport {

    @Test
    void aSharedScheduleKeepsEveryonesEditsNewestFirstButNotTheirChecks() throws Exception {
        UUID owner = person("소유자");
        UUID editor = personWithPhoto("편집자");
        String id = personalSchedule(owner, "주간 회의");
        assertThat(acceptLink(editor, shareLink(owner, id)).getStatusCode().is2xxSuccessful())
                .isTrue();

        patched(editor, id, "{\"title\": \"회의 4시로\", \"description\": \"비밀번호는 1234\"}");
        patched(owner, id, "{\"location\": \"강남역\"}");
        ResponseEntity<String> checked = send(
                editor,
                HttpMethod.PUT,
                "/v1/schedules/" + id + "/completions/" + inDays(2).toLocalDate(),
                "");
        assertThat(checked.getStatusCode()).as(checked.getBody()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode history = read(editor, "/v1/schedules/" + id + "/edit-history");

        assertThat(kinds(history)).containsExactly("EDITED", "EDITED", "CREATED");
        JsonNode latest = history.at("/content/0");
        assertThat(latest.at("/editor/userId").asText()).isEqualTo(owner.toString());
        assertThat(latest.at("/editor/isMe").asBoolean()).isFalse();
        assertThat(latest.at("/changes/0/field").asText()).isEqualTo("LOCATION");
        assertThat(latest.at("/changes/0/before").isNull()).isTrue();
        assertThat(latest.at("/changes/0/after/location").asText()).isEqualTo("강남역");
        JsonNode editorsEdit = history.at("/content/1");
        assertThat(editorsEdit.at("/editor/isMe").asBoolean()).isTrue();
        assertThat(editorsEdit.at("/editor/name").asText()).isEqualTo(nicknameOf(editor));
        assertThat(editorsEdit.at("/changes/0/before/title").asText()).isEqualTo("주간 회의");
        assertThat(editorsEdit.at("/changes/0/after/title").asText()).isEqualTo("회의 4시로");
        assertThat(editorsEdit.at("/changes/1/field").asText()).isEqualTo("NOTES");
        assertThat(history.toString()).doesNotContain("1234");
        assertThat(read(owner, "/v1/schedules/" + id).at("/lastEdit/byMe").asBoolean())
                .as("마지막 수정 줄은 그대로다")
                .isFalse();
        assertThat(status(person("남"), "/v1/schedules/" + id + "/edit-history")).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void aTeamScheduleIsReadByItsCreatorAndParticipantsOnly() throws Exception {
        UUID leader = person("모임장");
        UUID creator = person("만든이");
        UUID participant = person("참여자");
        UUID invited = person("초대만");
        JsonNode team = team(leader, "수정 기록 모임");
        joined(creator, team);
        joined(participant, team);
        joined(invited, team);
        String id = teamSchedule(
                creator,
                idOf(team),
                "디자인 리뷰",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + participant + "\", \"" + invited
                        + "\"], \"applyOpen\": false");
        attend(participant, id);
        OffsetDateTime later = inDays(3).plusHours(3);

        patched(creator, id, "{\"startAt\": \"" + later + "\", \"endAt\": \"" + later.plusHours(2) + "\"}");

        JsonNode history = read(participant, "/v1/schedules/" + id + "/edit-history");
        assertThat(kinds(history)).containsExactly("EDITED", "CREATED");
        assertThat(history.at("/content/0/changes/0/field").asText()).isEqualTo("TIME");
        assertThat(OffsetDateTime.parse(
                        history.at("/content/0/changes/0/after/startAt").asText()))
                .isEqualTo(later);
        assertThat(history.at("/content/0/changes/0/after/timezone").asText()).isEqualTo("Asia/Seoul");
        assertThat(kinds(read(creator, "/v1/schedules/" + id + "/edit-history")))
                .containsExactly("EDITED", "CREATED");
        assertThat(read(participant, "/v1/schedules/" + id).at("/sharing/role").asText())
                .as("새 모임 일정은 참여자 편집이 꺼져 있다 — 체크만 하는 참여자도 위에서 기록을 읽었다")
                .isEqualTo("CHECKER");

        ResponseEntity<String> toggled = send(
                creator,
                HttpMethod.PUT,
                "/v1/schedules/" + id + "/team/participants-can-edit",
                "{\"participantsCanEdit\": true}");
        assertThat(toggled.getStatusCode()).as(toggled.getBody()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode afterToggle = read(participant, "/v1/schedules/" + id + "/edit-history");
        assertThat(kinds(afterToggle)).containsExactly("EDITED", "EDITED", "CREATED");
        assertThat(afterToggle.at("/content/0/changes/0/field").asText()).isEqualTo("PARTICIPANTS_CAN_EDIT");
        assertThat(afterToggle
                        .at("/content/0/changes/0/before/participantsCanEdit")
                        .asBoolean())
                .isFalse();
        assertThat(afterToggle
                        .at("/content/0/changes/0/after/participantsCanEdit")
                        .asBoolean())
                .isTrue();
        for (UUID visitor : List.of(invited, leader)) {
            ResponseEntity<String> refused = get("/v1/schedules/" + id + "/edit-history", as(visitor));
            assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(code(refused)).isEqualTo("SCHEDULE_PARTICIPANT_ONLY");
        }
    }

    /** 지우기는 지움 표시라 기록은 남고(되살리면 돌아온다) 함께한 사람도 더는 읽지 못한다. */
    @Test
    void deletingTheScheduleKeepsItsHistoryOutOfReach() throws Exception {
        UUID owner = person("지울 사람");
        UUID editor = person("함께한 사람");
        String id = personalSchedule(owner, "지울 일정");
        acceptLink(editor, shareLink(owner, id));
        patched(editor, id, "{\"title\": \"고친 일정\"}");
        assertThat(rowsOf(id)).isEqualTo(2);

        assertThat(delete("/v1/schedules/" + id, as(owner)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(rowsOf(id)).isEqualTo(2);
        assertThat(get("/v1/schedules/" + id + "/edit-history", as(editor)).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/v1/schedules/" + id + "/edit-history", as(owner)).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private void patched(UUID userId, String id, String body) {
        ResponseEntity<String> response = send(userId, HttpMethod.PATCH, "/v1/schedules/" + id, body);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
    }

    private int rowsOf(String scheduleId) {
        return jdbc.queryForObject(
                // 바뀐 칸 없는 EDITED(마지막 수정 표시, 재설계 PR-E)는 기록 줄이 아니다 — 목록에 보이지 않는다.
                "SELECT count(*) FROM schedule_edit_history WHERE schedule_id = ?::uuid AND changes_enc IS NOT NULL",
                Integer.class,
                scheduleId);
    }

    private static List<String> kinds(JsonNode history) {
        List<String> kinds = new ArrayList<>();
        history.get("content").forEach(entry -> kinds.add(entry.get("kind").asText()));
        return kinds;
    }
}
