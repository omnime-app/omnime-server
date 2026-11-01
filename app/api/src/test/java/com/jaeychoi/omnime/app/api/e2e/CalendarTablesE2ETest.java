package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncCalendarAccount;
import com.jayway.jsonpath.JsonPath;

/**
 * <b>캘린더 연동을 새 표로 옮긴 뒤 앱이 보는 일정에 중복도 남의 일정도 없는가</b>를 실제 HTTP·실제 Postgres로 본다.
 *
 * <p>짝은 일정 행이 아니라 이음 표에 있고, 일정을 읽을 때 하위 조회로 붙는다. 그래서 (1) 같은 일정이 두 줄로 나오지 않는지,
 * (2) 같은 바깥 일정 id를 쓰는 다른 사람의 일정이 섞이지 않는지를 앱이 실제로 부르는 길(만들기·묶음 만들기·짝 묶음·고치기·
 * 목록·기간·회차·짝 목록·찾아보기·끄기, 네이버 연결·가져오기·끊기)마다 확인한다.
 *
 * <p>옛 표를 지운 뒤(배포 B)의 약속도 본다 — 가져온 일정의 출처는 {@code CALENDAR}이고, 앱 1.12.0이 읽는 응답 모양
 * ({@code source=IMPORTED}·{@code sourcePlatform}·{@code sourceChannelName}·{@code readOnly})은 그대로다. 단계마다 운영 점검과
 * 같은 판정({@code calendar-tables/deploy-b-after.sql}의 {@code zero} 줄을 지금 스키마로 옮긴 {@code calendar-invariants-now.sql})이 모두 0이다.
 */
@Import(CalendarTablesE2EConfig.class)
class CalendarTablesE2ETest extends WithdrawE2ESupport {

    private static final String APPLE = "apple_local";
    private static final String NAVER = "naver_calendar";

    @Autowired
    private FakeCalendarReader naver;

    @Autowired
    private CalendarAccountRepository calendarAccounts;

    @Autowired
    private SyncCalendarAccount syncCalendarAccount;

    private final OffsetDateTime day = OffsetDateTime.now(ZoneOffset.ofHours(9))
            .plusDays(10)
            .truncatedTo(ChronoUnit.DAYS)
            .withHour(9);

    @Test
    @DisplayName("아이폰 동기화의 모든 쓰기 뒤에도 같은 일정이 두 번 나오지 않고 남의 일정이 섞이지 않는다")
    void deviceSyncNeverDuplicatesOrLeaksSchedules() {
        UUID owner = newUser();
        UUID neighbor = newUser();
        UUID member = newUser();
        try {
            HttpHeaders mine = bearer(accessTokenFor(owner));
            HttpHeaders theirs = bearer(accessTokenFor(neighbor));
            HttpHeaders joined = bearer(accessTokenFor(member));

            // 두 사람이 같은 바깥 일정 id로 가져온다(같은 아이클라우드 캘린더를 본다고 치자).
            List<String> ownerImported = batch(mine, "EK-1", "EK-2", "EK-3");
            List<String> neighborImported = batch(theirs, "EK-1", "EK-2", "EK-3");
            assertThat(ownerImported).doesNotContainAnyElementsOf(neighborImported);

            // 앱이 다시 보낸 묶음과 한 건 만들기는 이미 만든 일정을 돌려준다 — 새로 만들지 않는다.
            assertThat(batch(mine, "EK-1", "EK-2", "EK-3")).containsExactlyElementsOf(ownerImported);
            assertThat(createPaired(mine, "EK-1")).isEqualTo(ownerImported.getFirst());

            // 내보낸 일정: 짝 묶음으로 붙이고, 같은 묶음을 다시 보내고, 남이 가진 짝을 다른 일정에 붙이려 한다.
            String exported = create(mine, "");
            String other = create(mine, "");
            assertThat(pairAll(mine, exported, "EK-4")).isNull();
            assertThat(pairAll(mine, exported, "EK-4")).isNull();
            assertThat(pairAll(mine, other, "EK-4")).isNotNull();
            // 이웃은 같은 EK-4를 자기 일정에 붙일 수 있다 — 짝은 사람마다 따로다.
            String neighborExported = create(theirs, "");
            assertThat(pairAll(theirs, neighborExported, "EK-4")).isNull();

            // 고쳐도 짝은 그대로다.
            patch(mine, exported, "{\"title\":\"고친 회의\"}");
            assertThat(JsonPath.<String>read(
                            get("/v1/schedules/" + exported, mine).getBody(), "$.externalCalendarEventId"))
                    .isEqualTo("EK-4");

            // 함께하는 사람에게는 한 번만 보인다.
            jdbc.update(
                    "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?::uuid, ?, 'VIEWER', NOW())",
                    ownerImported.get(1),
                    member);

            List<String> ownerSees = new ArrayList<>(ownerImported);
            ownerSees.add(exported);
            ownerSees.add(other);
            List<String> neighborSees = new ArrayList<>(neighborImported);
            neighborSees.add(neighborExported);

            expectEachOnceAndOnlyVisible(mine, owner, ownerSees);
            expectEachOnceAndOnlyVisible(theirs, neighbor, neighborSees);
            expectEachOnceAndOnlyVisible(joined, member, List.of(ownerImported.get(1)));

            expectPairs(mine, ownerImported, exported);
            expectPairs(theirs, neighborImported, neighborExported);
            assertThat(lookup(mine, ownerImported.getFirst(), neighborImported.getFirst()))
                    .containsExactly(ownerImported.getFirst());
            assertThat(invariantViolations()).isEmpty();
            // 아이폰에서 가져온 일정은 출처 CALENDAR이고 고칠 수 있다. 내보낸 일정은 손으로 만든 그대로다.
            assertThat(JsonPath.<String>read(
                            get("/v1/schedules/" + ownerImported.getFirst(), mine)
                                    .getBody(),
                            "$.source"))
                    .isEqualTo("CALENDAR");
            assertThat(JsonPath.<Boolean>read(
                            get("/v1/schedules/" + ownerImported.getFirst(), mine)
                                    .getBody(),
                            "$.readOnly"))
                    .isFalse();
            assertThat(JsonPath.<String>read(
                            get("/v1/schedules/" + exported, mine).getBody(), "$.source"))
                    .isEqualTo("MANUAL");

            // 끄면 내 가져온 일정만 사라진다. 이웃의 같은 id 일정은 그대로다.
            ResponseEntity<String> off = post("/v1/calendar-sync/apple_local/disconnect", mine, "{}");
            assertThat(off.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(JsonPath.<Integer>read(off.getBody(), "$.deleted")).isEqualTo(3);
            assertThat(pairItems(mine)).isEmpty();
            expectEachOnceAndOnlyVisible(mine, owner, List.of(exported, other));
            expectEachOnceAndOnlyVisible(theirs, neighbor, neighborSees);
            expectPairs(theirs, neighborImported, neighborExported);
            assertThat(invariantViolations()).isEmpty();
        } finally {
            purge(owner);
            purge(neighbor);
            purge(member);
        }
    }

    @Test
    @DisplayName("네이버 예약을 연결·가져오기·다시 가져오기·끊어도 같은 예약이 두 번 나오지 않고 남의 예약이 섞이지 않는다")
    void naverImportNeverDuplicatesOrLeaksBookings() {
        UUID owner = newUser();
        UUID neighbor = newUser();
        String ownerLogin = "minji-" + owner.toString().substring(0, 8);
        String neighborLogin = "seojun-" + neighbor.toString().substring(0, 8);
        try {
            HttpHeaders mine = bearer(accessTokenFor(owner));
            HttpHeaders theirs = bearer(accessTokenFor(neighbor));
            // 두 사람의 예약 주소가 같다 — 사람마다 따로 가져와야 한다.
            for (String login : List.of(ownerLogin, neighborLogin)) {
                naver.put(login, booking("/calendar/booking/b1.ics", "v1", "헤어컷", day));
                naver.put(login, booking("/calendar/booking/b2.ics", "v1", "치과", day.plusDays(1)));
            }

            assertThat(connect(mine, ownerLogin).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(connect(theirs, neighborLogin).getStatusCode()).isEqualTo(HttpStatus.OK);
            List<String> ownerBookings = rangeIds(mine);
            List<String> neighborBookings = rangeIds(theirs);
            assertThat(ownerBookings).hasSize(2).doesNotHaveDuplicates();
            assertThat(neighborBookings).hasSize(2).doesNotContainAnyElementsOf(ownerBookings);

            // 다시 가져온다: 하나는 바뀌고 하나는 사라지고 하나가 새로 생긴다. 같은 예약을 두 번 만들지 않는다.
            naver.put(ownerLogin, booking("/calendar/booking/b1.ics", "v2", "헤어컷(변경)", day.plusHours(2)));
            naver.remove(ownerLogin, "/calendar/booking/b2.ics");
            naver.put(ownerLogin, booking("/calendar/booking/b3.ics", "v1", "네일", day.plusDays(2)));
            syncCalendarAccount.sync(
                    calendarAccounts.findByUserIdAndProviderKey(owner, NAVER).orElseThrow());
            syncCalendarAccount.sync(
                    calendarAccounts.findByUserIdAndProviderKey(owner, NAVER).orElseThrow());

            List<String> afterResync = rangeIds(mine);
            assertThat(afterResync).hasSize(2).doesNotHaveDuplicates().contains(ownerBookings.getFirst());
            expectEachOnceAndOnlyVisible(mine, owner, afterResync);
            expectEachOnceAndOnlyVisible(theirs, neighbor, neighborBookings);
            assertThat(JsonPath.<String>read(
                            get("/v1/calendar-sync/accounts/naver_calendar", mine)
                                    .getBody(),
                            "$.username"))
                    .isEqualTo(ownerLogin);
            assertThat(invariantViolations()).isEmpty();
            // 앱 1.12.0이 읽는 모양 그대로다 — 출처는 이음에서 읽어 IMPORTED·제공자 키·캘린더 이름으로 싣는다. 저장된 출처는
            // CALENDAR이고 출처 칸은 비어 있다.
            String booking =
                    get("/v1/schedules/" + ownerBookings.getFirst(), mine).getBody();
            assertThat(JsonPath.<String>read(booking, "$.source")).isEqualTo("IMPORTED");
            assertThat(JsonPath.<String>read(booking, "$.sourcePlatform")).isEqualTo(NAVER);
            assertThat(JsonPath.<String>read(booking, "$.sourceChannelName")).isEqualTo("네이버 예약");
            assertThat(JsonPath.<Boolean>read(booking, "$.readOnly")).isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT kind || '/' || COALESCE(platform, '-') FROM schedule_origins WHERE schedule_id = ?::uuid",
                            String.class,
                            ownerBookings.getFirst()))
                    .isEqualTo("CALENDAR_SERVER/-");

            // 끊으면 내 예약만 사라진다.
            assertThat(delete("/v1/calendar-sync/accounts/naver_calendar", mine)
                            .getStatusCode()
                            .is2xxSuccessful())
                    .isTrue();
            assertThat(rangeIds(mine)).isEmpty();
            expectEachOnceAndOnlyVisible(theirs, neighbor, neighborBookings);
            assertThat(invariantViolations()).isEmpty();
        } finally {
            purge(owner);
            purge(neighbor);
        }
    }

    /**
     * 일정이 보이는 길 셋(기간·회차·목록)에서 기대한 일정이 정확히 한 번씩만 나오고, 그 밖의 일정은 하나도 없다. 나오는 일정은
     * 모두 그 사람이 주인이거나 함께하는 일정이다.
     */
    private void expectEachOnceAndOnlyVisible(HttpHeaders auth, UUID viewer, List<String> expected) {
        List<String> range = rangeIds(auth);
        List<String> occurrences =
                JsonPath.read(get("/v1/schedules/occurrences?" + window(), auth).getBody(), "$[*].id");
        List<String> listed = JsonPath.read(
                get("/v1/schedules?limit=100&from=" + encoded(day.minusDays(1)), auth)
                        .getBody(),
                "$.content[*].id");
        for (List<String> seen : List.of(range, occurrences, listed)) {
            assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
            for (String id : seen) {
                assertThat(jdbc.queryForObject(
                                """
                                SELECT count(*) FROM schedules s
                                 WHERE s.id = ?::uuid AND (s.user_id = ?
                                       OR EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id AND m.user_id = ?))
                                """,
                                Integer.class,
                                id,
                                viewer,
                                viewer))
                        .as("남의 일정이 보인다: " + id)
                        .isEqualTo(1);
            }
        }
    }

    private void expectPairs(HttpHeaders auth, List<String> imported, String exported) {
        List<String> items = pairItems(auth);
        List<String> expected = new ArrayList<>(imported);
        expected.add(exported);
        assertThat(items).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
    }

    private List<String> pairItems(HttpHeaders auth) {
        return JsonPath.read(get("/v1/calendar-sync/apple_local/pairs", auth).getBody(), "$.items[*].scheduleId");
    }

    private List<String> rangeIds(HttpHeaders auth) {
        return JsonPath.read(get("/v1/schedules/range?" + window(), auth).getBody(), "$[*].id");
    }

    private String window() {
        return "from=" + encoded(day.minusDays(1)) + "&to=" + encoded(day.plusDays(30));
    }

    /** 질의 문자열에 그대로 싣는다. UTC로 적어 '+'(공백으로 읽힌다)가 생기지 않게 한다. */
    private static String encoded(OffsetDateTime time) {
        return time.withOffsetSameInstant(ZoneOffset.UTC).toString();
    }

    private List<String> batch(HttpHeaders auth, String... eventIds) {
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < eventIds.length; i++) {
            if (i > 0) {
                items.append(',');
            }
            items.append(scheduleBody(
                    day.plusHours(i),
                    "\"externalCalendarProvider\":\"" + APPLE + "\",\"externalCalendarEventId\":\"" + eventIds[i]
                            + "\""));
        }
        ResponseEntity<String> created = post("/v1/schedules/batch", auth, "{\"schedules\":[" + items + "]}");
        assertThat(created.getStatusCode().is2xxSuccessful()).isTrue();
        return JsonPath.read(created.getBody(), "$.results[*].schedule.id");
    }

    private String createPaired(HttpHeaders auth, String eventId) {
        return create(
                auth, "\"externalCalendarProvider\":\"" + APPLE + "\",\"externalCalendarEventId\":\"" + eventId + "\"");
    }

    private String create(HttpHeaders auth, String pairFields) {
        ResponseEntity<String> created = post("/v1/schedules", auth, scheduleBody(day.plusHours(5), pairFields));
        assertThat(created.getStatusCode().is2xxSuccessful()).isTrue();
        return JsonPath.read(created.getBody(), "$.id");
    }

    private String scheduleBody(OffsetDateTime start, String pairFields) {
        String extra = pairFields.isEmpty() ? "" : "," + pairFields;
        return """
                {"title":"병원","startAt":"%s","endAt":"%s","allDay":false,"timezone":"Asia/Seoul"%s}
                """
                .formatted(start, start.plusHours(1), extra);
    }

    /** 한 건만 보낸 짝 묶음의 거절 사유. 적었으면 비어 있다. */
    private String pairAll(HttpHeaders auth, String scheduleId, String eventId) {
        ResponseEntity<String> paired = post(
                "/v1/schedules/external-calendar-pairs",
                auth,
                """
                {"pairs":[{"scheduleId":"%s","externalCalendarProvider":"%s","externalCalendarEventId":"%s"}]}
                """
                        .formatted(scheduleId, APPLE, eventId));
        assertThat(paired.getStatusCode()).isEqualTo(HttpStatus.OK);
        return JsonPath.read(paired.getBody(), "$.results[0].rejection");
    }

    private List<String> lookup(HttpHeaders auth, String... ids) {
        StringBuilder body = new StringBuilder("{\"ids\":[");
        for (int i = 0; i < ids.length; i++) {
            body.append(i > 0 ? "," : "").append('"').append(ids[i]).append('"');
        }
        body.append("]}");
        return JsonPath.read(post("/v1/schedules/lookup", auth, body.toString()).getBody(), "$.schedules[*].id");
    }

    private void patch(HttpHeaders auth, String scheduleId, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.addAll(auth);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> patched = http.exchange(
                "/v1/schedules/" + scheduleId, HttpMethod.PATCH, new HttpEntity<>(body, headers), String.class);
        assertThat(patched.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> connect(HttpHeaders auth, String login) {
        HttpHeaders headers = new HttpHeaders();
        headers.addAll(auth);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(
                "/v1/calendar-sync/accounts/naver_calendar",
                HttpMethod.PUT,
                new HttpEntity<>("{\"username\":\"" + login + "\",\"password\":\"app-password\"}", headers),
                String.class);
    }

    private static RemoteEvent booking(String id, String version, String title, OffsetDateTime start) {
        return new RemoteEvent(id, version, title, null, null, start, start.plusHours(1), false, "Asia/Seoul", false);
    }

    /** 운영 점검 파일의 {@code zero} 줄 중 0이 아닌 것. */
    private List<String> invariantViolations() {
        try (InputStream in = getClass().getResourceAsStream("/calendar-tables/calendar-invariants-now.sql")) {
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return jdbc
                    .query(
                            sql,
                            (rs, row) ->
                                    rs.getString("kind") + " " + rs.getString("check_name") + " " + rs.getLong("value"))
                    .stream()
                    .filter(line -> line.startsWith("zero ") && !line.endsWith(" 0"))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
