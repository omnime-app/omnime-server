package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ShiftDesk;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreSchedule;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftEnded;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsks;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-C로 옮긴 운영 모양 세계에서 근무를 쓰는 길을 실제 HTTP로 돌린다(L1의 "옮긴 뒤 쓰기"). 세계는 응답 대조와 같은 길로 만든다
 * ({@link ProdShapeWorld#loadAtBaselineThenMigrate}).
 *
 * <ul>
 *   <li>옮긴 근무가 옛 값으로 보인다(개인 근무 시간대 있음·지운 시간대의 복사값, 근무표 근무)
 *   <li>근무 넣기 · 같은 날 같은 시간대 두 번(빼고 알림) · 시간대 바꾸기 · 그날 이미 있는 시간대로 바꾸기(409) · 잠금 없이 바로 넣기(트리거가 막음) ·
 *       되살리기 겹침(SHIFT_TAKEN)
 *   <li>종류 성격을 근무에서 바꾸거나 종류를 지우면 근무가 끝난다 — 근무 종료 알림 후보에서 빠지고, 연장은 400, Omni 근무 합계에서 빠진다(옮기기 전에는
 *       남아 셌다 — 설계 4-2·7절이 고친 것)
 *   <li>다시 게시해도 근무표 근무 표시가 남는다
 * </ul>
 *
 * 걸음마다 점검 조회문이 0줄이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(RosterCellsMigratedWorldE2ETest.NoOutsideAi.class)
class ScheduleShiftsMigratedWorldE2ETest {

    private static final BlankPostgres POSTGRES = new BlankPostgres();
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static final LocalDate TODAY = ProdShapeWorld.today();
    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";
    private static final UUID JISU = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID MINJI = UUID.fromString("a1000000-0000-4000-8000-000000000002");
    private static final String MINJI_SHIFTS = "ca000002-0000-4000-8000-000000000006";
    private static final String DAY = "5f000002-0000-4000-8000-000000000001";
    private static final String NIGHT = "5f000002-0000-4000-8000-000000000002";

    static {
        POSTGRES.start();
        REDIS.start();
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), TODAY);
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TokenIssuer tokens;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RestoreSchedule restoreSchedule;

    @Autowired
    private ShiftOvertimeAsks asks;

    @Autowired
    private ShiftDesk shiftDesk;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void everyShiftWritePathAfterTheMigrationKeepsOneShiftPerDayAndEndsShiftsLeavingTheirKind() throws Exception {
        theWorldHolds("옮긴 직후");

        // ---- 0. 옮긴 근무가 옛 값으로 보인다.
        JsonNode day = schedule(MINJI, "5c000000-0000-4000-8000-000000000201");
        assertThat(day.at("/shift/code").asText()).isEqualTo("D");
        assertThat(day.at("/shift/typeId").asText()).isEqualTo(DAY);
        assertThat(day.at("/shift/breakMinutes").asInt()).isEqualTo(30);
        assertThat(day.at("/shift/overtime/minutes").asInt()).isEqualTo(30);
        JsonNode orphan = schedule(MINJI, "5c000000-0000-4000-8000-000000000203");
        assertThat(orphan.at("/shift/code").asText()).isEqualTo("E");
        assertThat(orphan.at("/shift/name").asText()).isEqualTo("이브닝");
        assertThat(orphan.at("/shift").has("typeId"))
                .as("지운 시간대는 id를 싣지 않는다(옮기기 전과 같다)")
                .isFalse();
        assertThat(orphan.at("/shift").has("breakMinutes")).as("모르는 휴게는 빠진다").isFalse();

        // ---- 1. 근무 넣기 · 같은 날 같은 시간대 두 번.
        LocalDate d20 = TODAY.plusDays(20);
        JsonNode made = ok(send(
                MINJI,
                HttpMethod.POST,
                "/v1/categories/" + MINJI_SHIFTS + "/shift-schedules",
                "{\"timezone\":\"Asia/Seoul\",\"days\":[{\"date\":\"" + d20 + "\",\"shiftTypeId\":\"" + DAY + "\"},"
                        + "{\"date\":\"" + d20 + "\",\"shiftTypeId\":\"" + NIGHT + "\"}]}"));
        assertThat(made.get("created")).hasSize(2);
        String madeDay = idOfCode(made.get("created"), "D");
        String madeNight = idOfCode(made.get("created"), "N");
        JsonNode again = ok(send(
                MINJI,
                HttpMethod.POST,
                "/v1/categories/" + MINJI_SHIFTS + "/shift-schedules",
                "{\"timezone\":\"Asia/Seoul\",\"days\":[{\"date\":\"" + d20 + "\",\"shiftTypeId\":\"" + DAY + "\"}]}"));
        assertThat(again.get("created")).isEmpty();
        assertThat(again.at("/skipped/0/reason").asText()).isEqualTo("ALREADY_EXISTS");
        theWorldHolds("근무 넣기 뒤");

        // ---- 2. 잠금을 지나지 않고 바로 넣어도 트리거가 막는다.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE schedule_shifts SET shift_type_id = ?::uuid WHERE schedule_id = ?::uuid",
                        DAY,
                        madeNight))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("schedule_shifts_one_per_day");

        // ---- 3. 시간대 바꾸기: 그날 이미 있는 시간대로는 409, 빈 날의 다른 시간대로는 바뀐다.
        ResponseEntity<String> taken =
                send(MINJI, HttpMethod.PATCH, "/v1/schedules/" + madeNight, "{\"shiftTypeId\":\"" + DAY + "\"}");
        assertThat(taken.getStatusCode()).as(taken.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(taken.getBody()).contains("SHIFT_ALREADY_EXISTS");
        ok(send(MINJI, HttpMethod.DELETE, "/v1/schedules/" + madeDay, null));
        JsonNode retyped =
                ok(send(MINJI, HttpMethod.PATCH, "/v1/schedules/" + madeNight, "{\"shiftTypeId\":\"" + DAY + "\"}"));
        assertThat(retyped.at("/shift/code").asText()).isEqualTo("D");
        assertThat(jdbc.queryForObject(
                        "SELECT shift_type_id::text FROM schedule_shifts WHERE schedule_id = ?::uuid",
                        String.class,
                        madeNight))
                .isEqualTo(DAY);
        theWorldHolds("시간대 바꾸기 뒤");

        // ---- 4. 되살리기 겹침: 지운 데이(madeDay)를 같은 날 데이가 살아 있는데 되살리면 SHIFT_TAKEN.
        assertThatThrownBy(() -> restoreSchedule.restore(MINJI, UUID.fromString(madeDay)))
                .isInstanceOf(ShiftAlreadyExistsException.class);
        // 옮기기 전부터 있던 모양 — 204(201과 같은 날 같은 시간대, 지움)도 같다.
        assertThatThrownBy(
                        () -> restoreSchedule.restore(MINJI, UUID.fromString("5c000000-0000-4000-8000-000000000204")))
                .isInstanceOf(ShiftAlreadyExistsException.class);
        theWorldHolds("되살리기 겹침 뒤");

        // ---- 5. 종류 성격을 근무에서 바꾸면 근무가 끝난다.
        Instant typeEnd = endedShiftIn("알바 A");
        // ---- 6. 종류를 지워도 근무가 끝난다.
        Instant deleteEnd = endedShiftIn("알바 B");
        assertThat(typeEnd).isNotNull();
        assertThat(deleteEnd).isNotNull();
        theWorldHolds("성격 바꾸기·종류 지우기 뒤");

        // ---- 7. 다시 게시해도 근무표 근무 표시가 남는다.
        ResponseEntity<String> publish = send(JISU, HttpMethod.POST, "/v1/rosters/" + CAFE + "/publish", "{}");
        if (publish.getStatusCode() == HttpStatus.CONFLICT) {
            int open = json.readTree(publish.getBody())
                    .get("details")
                    .get(0)
                    .get("openWarnings")
                    .asInt();
            publish = send(
                    JISU,
                    HttpMethod.POST,
                    "/v1/rosters/" + CAFE + "/publish",
                    "{\"confirmedOpenWarnings\":" + open + "}");
        }
        ok(publish);
        assertThat(schedule(MINJI, "5c000000-0000-4000-8000-000000000501")
                        .at("/team/shift/code")
                        .asText())
                .isEqualTo("D");
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM roster_cells c
                         WHERE c.roster_id = ?::uuid AND c.schedule_id IS NOT NULL
                           AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.schedule_id = c.schedule_id
                                              AND f.shift_type_id = c.shift_type_id AND f.shift_date = c.work_date)
                        """,
                        Long.class,
                        CAFE))
                .as("게시본 칸이 가리키는 일정마다 근무 줄 = 그 칸의 시간대·날")
                .isZero();
        theWorldHolds("다시 게시 뒤");
    }

    /**
     * 새 근무 종류에 시간대 하나와 어제 끝난 근무 하나(미리 넣은 것처럼 고친 때를 앞당긴다) — 근무 종료 알림 후보·연장·합계에 든다. 이름이 "A"로 끝나면 성격을
     * 일정으로 바꾸고, "B"로 끝나면 종류를 지운 뒤 셋 다에서 빠지는지 본다.
     *
     * @return 그 근무의 끝
     */
    private Instant endedShiftIn(String name) throws Exception {
        JsonNode category = ok(send(
                MINJI,
                HttpMethod.POST,
                "/v1/categories",
                "{\"name\":\"" + name + "\",\"color\":\"#8899AA\",\"type\":\"SHIFT\"}"));
        String categoryId = category.get("id").asText();
        JsonNode types = ok(
                send(
                        MINJI,
                        HttpMethod.PUT,
                        "/v1/categories/" + categoryId + "/shift-types",
                        "{\"shiftTypes\":[{\"name\":\"오전\",\"code\":\"M\",\"start\":\"09:00\",\"end\":\"13:00\",\"breakMinutes\":0}]}"));
        String type = types.get(0).get("id").asText();
        LocalDate yesterday = TODAY.minusDays(1);
        JsonNode made = ok(send(
                MINJI,
                HttpMethod.POST,
                "/v1/categories/" + categoryId + "/shift-schedules",
                "{\"timezone\":\"Asia/Seoul\",\"days\":[{\"date\":\"" + yesterday + "\",\"shiftTypeId\":\"" + type
                        + "\"}]}"));
        String shift = made.at("/created/0/id").asText();
        jdbc.update("UPDATE schedules SET updated_at = start_at - interval '1 day' WHERE id = ?::uuid", shift);
        Instant end = jdbc.queryForObject(
                        "SELECT end_at FROM schedules WHERE id = ?::uuid", java.sql.Timestamp.class, shift)
                .toInstant();
        assertThat(endedIds(end)).as(name + ": 끝난 근무로 찾는다").contains(UUID.fromString(shift));
        assertThat(totals(end)).as(name + ": 합계에 든다").contains(UUID.fromString(shift));

        if (name.endsWith("A")) {
            ok(send(MINJI, HttpMethod.PATCH, "/v1/categories/" + categoryId + "/type", "{\"type\":\"PLAIN\"}"));
        } else {
            ok(send(MINJI, HttpMethod.DELETE, "/v1/categories/" + categoryId, null));
        }

        assertThat(endedIds(end)).as(name + ": 근무 종료 알림이 가지 않는다").doesNotContain(UUID.fromString(shift));
        ResponseEntity<String> overtime = send(
                MINJI, HttpMethod.PUT, "/v1/schedules/" + shift + "/overtime", "{\"minutes\":30,\"side\":\"AFTER\"}");
        assertThat(overtime.getStatusCode())
                .as(name + ": 연장 " + overtime.getBody())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(overtime.getBody()).contains("NOT_A_SHIFT");
        assertThat(totals(end)).as(name + ": Omni 근무 합계에서 빠진다").doesNotContain(UUID.fromString(shift));
        assertThat(schedule(MINJI, shift).has("shift")).as(name + ": 근무 표시가 없다").isFalse();
        return end;
    }

    private List<UUID> endedIds(Instant end) {
        return asks.endedBetween(end.minusSeconds(60), end.plusSeconds(60), null, 100).stream()
                .map(ShiftEnded::scheduleId)
                .toList();
    }

    private List<UUID> totals(Instant end) {
        return shiftDesk.shiftsBetween(MINJI, end.minusSeconds(86_400), end.plusSeconds(60)).stream()
                .map(ShiftDesk.MyShift::id)
                .toList();
    }

    private void theWorldHolds(String when) {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).as(when + ": 점검 조회문").isEmpty();
    }

    private static String idOfCode(JsonNode created, String code) {
        for (JsonNode schedule : created) {
            if (code.equals(schedule.at("/shift/code").asText())) {
                return schedule.get("id").asText();
            }
        }
        throw new AssertionError("no created shift with code " + code + ": " + created);
    }

    private JsonNode schedule(UUID owner, String id) throws Exception {
        return ok(send(owner, HttpMethod.GET, "/v1/schedules/" + id, null));
    }

    private JsonNode ok(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getStatusCode() + " " + response.getBody())
                .isTrue();
        return response.getBody() == null || response.getBody().isBlank()
                ? json.createObjectNode()
                : json.readTree(response.getBody());
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokens.issueAccessToken(user).value());
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }
}
