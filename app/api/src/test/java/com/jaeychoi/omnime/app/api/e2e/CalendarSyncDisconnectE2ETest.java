package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.jayway.jsonpath.JsonPath;

/**
 * <b>애플 캘린더 동기화 끄기를 실제 앱 조립으로.</b> 앱이 쓰는 그대로 — 가져온 일정은 만들기 요청에 짝을 싣고, 내보낸 일정은
 * 수정으로 짝을 붙인다 — 심은 뒤, 짝 목록을 세고 끄고 세대를 다시 읽는다.
 *
 * <p>단위·영속성 시험이 규칙을 하나씩 본다면, 여기서는 <b>만들기·수정 경로가 적은 방향을 끄기가 그대로 읽는지</b>와 <b>유스케이스
 * 빈이 트랜잭션 프록시로 조립되어 한 번에 성공하는지</b>를 본다.
 */
class CalendarSyncDisconnectE2ETest extends WithdrawE2ESupport {

    @Test
    @DisplayName("끄면 가져온 일정과 기기가 가려낸 옛 사본은 지우고, 내보낸 일정은 짝만 풀고, 세대를 올린다")
    void turningSyncOffRestoresTheServerToBeforeSync() {
        UUID owner = newUser();
        UUID member = newUser();
        try {
            HttpHeaders auth = bearer(accessTokenFor(owner));
            String imported =
                    create(auth, "\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"EK-1\"");
            String oldCopy = create(auth, "");
            pair(auth, oldCopy, "EK-2");
            String exported = create(auth, "");
            pair(auth, exported, "EK-3");
            jdbc.update(
                    "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?::uuid, ?, 'VIEWER', NOW())",
                    imported,
                    member);

            String listed = get("/v1/calendar-sync/apple_local/pairs", auth).getBody();
            assertThat(JsonPath.<List<Boolean>>read(listed, "$.items[?(@.imported == true)].shared"))
                    .containsExactly(true);
            assertThat(JsonPath.<List<Object>>read(listed, "$.items")).hasSize(3);

            ResponseEntity<String> off = post(
                    "/v1/calendar-sync/apple_local/disconnect",
                    auth,
                    "{\"importedScheduleIds\":[\"" + oldCopy + "\"]}");

            assertThat(off.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(JsonPath.<Integer>read(off.getBody(), "$.deleted")).isEqualTo(2);
            assertThat(JsonPath.<Integer>read(off.getBody(), "$.deletedShared")).isEqualTo(1);
            assertThat(JsonPath.<Integer>read(off.getBody(), "$.unpaired")).isEqualTo(1);
            assertThat(JsonPath.<Integer>read(off.getBody(), "$.generation")).isEqualTo(1);
            assertThat(JsonPath.<List<String>>read(off.getBody(), "$.pairedScheduleIds"))
                    .containsExactlyInAnyOrder(imported, oldCopy, exported);

            assertThat(get("/v1/schedules/" + imported, auth).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(get("/v1/schedules/" + oldCopy, auth).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            String kept = get("/v1/schedules/" + exported, auth).getBody();
            assertThat(JsonPath.<String>read(kept, "$.externalCalendarEventId")).isNull();
            assertThat(JsonPath.<List<Object>>read(
                            get("/v1/calendar-sync/apple_local/pairs", auth).getBody(), "$.items"))
                    .isEmpty();
            assertThat(JsonPath.<Integer>read(
                            get("/v1/calendar-sync/apple_local/state", auth).getBody(), "$.generation"))
                    .isEqualTo(1);
        } finally {
            purge(owner);
            purge(member);
        }
    }

    /**
     * 끄고 다시 켜면 같은 바깥 일정은 같은 일정으로 돌아온다 — 끈 동안에는 어디에도 없고, 다시 가져와도 두 벌이 되지 않는다(한 건·묶음
     * 모두). 사람이 Omnime에서 지운 일정은 되살아나지 않는다 — 지우기는 원본까지 가고, 원본이 남아 다시 오면 새 일정이 된다(진짜
     * 삭제였을 때와 같다).
     */
    @Test
    @DisplayName("끄고 다시 켜면 가져온 일정이 같은 id로 돌아오고 두 벌이 되지 않는다")
    void turningSyncBackOnBringsTheSameSchedulesBack() {
        UUID owner = newUser();
        try {
            HttpHeaders auth = bearer(accessTokenFor(owner));
            String single = create(
                    auth, "\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"EK-ON-1\"");
            String batched = create(
                    auth, "\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"EK-ON-2\"");
            String removedByUser = create(
                    auth, "\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"EK-ON-3\"");
            assertThat(http.exchange(
                                    "/v1/schedules/" + removedByUser,
                                    HttpMethod.DELETE,
                                    new HttpEntity<>(auth),
                                    String.class)
                            .getStatusCode())
                    .isEqualTo(HttpStatus.NO_CONTENT);

            ResponseEntity<String> off =
                    post("/v1/calendar-sync/apple_local/disconnect", auth, "{\"importedScheduleIds\":[]}");
            assertThat(off.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(get("/v1/schedules/" + single, auth).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(get("/v1/schedules/range?from=2026-09-30T15:00:00Z&to=2026-10-02T15:00:00Z", auth)
                            .getBody())
                    .doesNotContain(single)
                    .doesNotContain(batched);
            assertThat(JsonPath.<List<Object>>read(
                            get("/v1/calendar-sync/apple_local/pairs", auth).getBody(), "$.items"))
                    .isEmpty();

            ResponseEntity<String> again = post(
                    "/v1/schedules",
                    auth,
                    """
                    {"title":"병원","startAt":"2026-10-01T09:00:00+09:00","endAt":"2026-10-01T10:00:00+09:00",
                     "allDay":false,"timezone":"Asia/Seoul",
                     "externalCalendarProvider":"apple_local","externalCalendarEventId":"EK-ON-1"}
                    """);
            assertThat(again.getStatusCode().is2xxSuccessful())
                    .as(again.getBody())
                    .isTrue();
            assertThat(JsonPath.<String>read(again.getBody(), "$.id")).isEqualTo(single);
            ResponseEntity<String> batch = post(
                    "/v1/schedules/batch",
                    auth,
                    """
                    {"schedules":[
                     {"title":"병원","startAt":"2026-10-01T09:00:00+09:00","endAt":"2026-10-01T10:00:00+09:00",
                      "allDay":false,"timezone":"Asia/Seoul",
                      "externalCalendarProvider":"apple_local","externalCalendarEventId":"EK-ON-2"},
                     {"title":"병원","startAt":"2026-10-01T09:00:00+09:00","endAt":"2026-10-01T10:00:00+09:00",
                      "allDay":false,"timezone":"Asia/Seoul",
                      "externalCalendarProvider":"apple_local","externalCalendarEventId":"EK-ON-3"}]}
                    """);
            assertThat(batch.getStatusCode().is2xxSuccessful())
                    .as(batch.getBody())
                    .isTrue();
            List<String> ids = JsonPath.read(batch.getBody(), "$.results[*].schedule.id");
            assertThat(ids.get(0)).isEqualTo(batched);
            assertThat(ids.get(1)).as("사람이 지운 일정은 되살리지 않는다").isNotEqualTo(removedByUser);

            assertThat(JsonPath.<List<String>>read(
                            get("/v1/calendar-sync/apple_local/pairs", auth).getBody(), "$.items[*].scheduleId"))
                    .containsExactlyInAnyOrder(single, batched, ids.get(1));
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM schedules WHERE user_id = ? AND deleted_at IS NULL",
                            Integer.class,
                            owner))
                    .isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM schedules WHERE user_id = ?", Integer.class, owner))
                    .as("되살린 것은 새 행이 아니다 — 지운 채 남은 것은 사람이 지운 하나뿐")
                    .isEqualTo(4);
        } finally {
            purge(owner);
        }
    }

    private String create(HttpHeaders auth, String pairFields) {
        String extra = pairFields.isEmpty() ? "" : "," + pairFields;
        ResponseEntity<String> created = post(
                "/v1/schedules",
                auth,
                """
                {"title":"병원","startAt":"2026-10-01T09:00:00+09:00","endAt":"2026-10-01T10:00:00+09:00",
                 "allDay":false,"timezone":"Asia/Seoul"%s}
                """
                        .formatted(extra));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return JsonPath.read(created.getBody(), "$.id");
    }

    private void pair(HttpHeaders auth, String scheduleId, String eventId) {
        HttpHeaders headers = new HttpHeaders();
        headers.addAll(auth);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> patched = http.exchange(
                "/v1/schedules/" + scheduleId,
                HttpMethod.PATCH,
                new HttpEntity<>(
                        "{\"externalCalendarProvider\":\"apple_local\",\"externalCalendarEventId\":\"" + eventId
                                + "\"}",
                        headers),
                String.class);
        assertThat(patched.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
