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
