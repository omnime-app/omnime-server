package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: 음력으로 고른 일정은 실제 HTTP·Postgres·조립에서 음력을 따라 돌고, 서버는 앱이 셈한 날을 믿지 않는다.
 *
 * <p>날짜 짝은 자료 파일과 공유 사례표({@code api/fixtures/lunar-occurrence-cases.json})의 것이다 — 2026-10-30·2027-10-19 = 음력 9월
 * 20일, 2025-08-03 = 음력 윤6월 10일(2026년에는 윤6월이 없어 평달 2026-07-23).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class LunarScheduleE2ETest {

    private static final String KOREAN_NINE_TWENTY = "{\"calendar\":\"KOREAN\",\"month\":9,\"day\":20,\"leap\":false}";

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    private final ObjectMapper json = new ObjectMapper();
    private UUID alice;
    private UUID bob;
    private UUID team;

    @BeforeEach
    void setUp() {
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        if (team != null) {
            TeamCleanup.delete(jdbc, "id = ?", team);
        }
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("음력 매년 일정은 해마다 같은 음력 날에 돌고, 기간·회차·상세 응답에 음력 날이 실린다")
    void yearlyLunarScheduleFollowsTheLunarDateAcrossYears() throws Exception {
        JsonNode created = created(post("/v1/schedules", alice, schedule("2026-10-30", "YEARLY", KOREAN_NINE_TWENTY)));
        String id = created.get("id").asText();
        assertThat(created.get("lunar")).isEqualTo(json.readTree(KOREAN_NINE_TWENTY));

        List<String> in2027 = occurrenceDates(alice, "2027-09-30T15:00:00Z", "2027-11-14T15:00:00Z", id);
        assertThat(in2027).containsExactly("2027-10-19");
        List<String> in2028 = occurrenceDates(alice, "2028-10-14T15:00:00Z", "2028-11-29T15:00:00Z", id);
        assertThat(in2028).containsExactly("2028-11-06");

        JsonNode occurrence =
                rows(ok(get("/v1/schedules/occurrences?from=2027-09-30T15:00:00Z&to=2027-11-14T15:00:00Z", alice)))
                        .stream()
                        .filter(row -> row.get("id").asText().equals(id))
                        .findFirst()
                        .orElseThrow();
        assertThat(occurrence.get("lunar").get("month").asInt()).isEqualTo(9);
        assertThat(java.time.OffsetDateTime.parse(
                        occurrence.get("occurrenceStartAt").asText()))
                .isEqualTo(java.time.OffsetDateTime.parse("2027-10-19T00:00:00Z"));

        JsonNode rangeRow =
                rows(ok(get("/v1/schedules/range?from=2027-09-30T15:00:00Z&to=2027-11-14T15:00:00Z", alice))).stream()
                        .filter(row -> row.get("id").asText().equals(id))
                        .findFirst()
                        .orElseThrow();
        assertThat(rangeRow.get("lunar")).isEqualTo(json.readTree(KOREAN_NINE_TWENTY));
        assertThat(json.readTree(ok(get("/v1/schedules/" + id, alice))).get("lunar"))
                .isEqualTo(json.readTree(KOREAN_NINE_TWENTY));
        assertThat(rows(json.readTree(ok(get("/v1/schedules/search?q=음력", alice)))
                        .get("content")
                        .toString()))
                .anySatisfy(
                        row -> assertThat(row.get("lunar").get("day").asInt()).isEqualTo(20));
    }

    @Test
    @DisplayName("윤달로 시작한 매년 일정은 윤달이 없는 해에 같은 달 평달로 간다")
    void leapMonthYearlyFallsBackToTheNormalMonth() throws Exception {
        String leapSixTen = "{\"calendar\":\"KOREAN\",\"month\":6,\"day\":10,\"leap\":true}";
        String id = created(post("/v1/schedules", alice, schedule("2025-08-03", "YEARLY", leapSixTen)))
                .get("id")
                .asText();

        assertThat(occurrenceDates(alice, "2026-06-30T15:00:00Z", "2026-08-30T15:00:00Z", id))
                .containsExactly("2026-07-23");
    }

    @Test
    @DisplayName("서버는 앱이 셈한 날을 다시 셈한다 — 다른 음력 날·자료 범위 밖·모르는 달력은 400")
    void serverRechecksTheLunarDate() {
        assertCode(
                post("/v1/schedules", alice, schedule("2026-10-31", "YEARLY", KOREAN_NINE_TWENTY)),
                "LUNAR_DATE_MISMATCH");
        assertCode(
                post(
                        "/v1/schedules",
                        alice,
                        schedule(
                                "2051-03-01",
                                "NONE",
                                "{\"calendar\":\"KOREAN\",\"month\":1,\"day\":1,\"leap\":false}")),
                "LUNAR_OUT_OF_RANGE");
        assertCode(
                post(
                        "/v1/schedules",
                        alice,
                        schedule(
                                "2026-10-30",
                                "YEARLY",
                                "{\"calendar\":\"CHINESE\",\"month\":9,\"day\":20,\"leap\":false}")),
                "LUNAR_CALENDAR_UNSUPPORTED");
        assertThat(count("SELECT COUNT(*) FROM schedules WHERE user_id = ?", alice))
                .isZero();
    }

    @Test
    @DisplayName("날을 보낸 수정이 음력을 비우면 양력으로 바뀌고, 날을 보내지 않은 수정은 음력을 그대로 둔다")
    void updateToSolarRemovesTheLunarRow() throws Exception {
        String id = created(post("/v1/schedules", alice, schedule("2026-10-30", "YEARLY", KOREAN_NINE_TWENTY)))
                .get("id")
                .asText();

        JsonNode renamed =
                json.readTree(ok(send(alice, HttpMethod.PATCH, "/v1/schedules/" + id, "{\"title\":\"생신\"}")));
        assertThat(renamed.get("lunar")).isEqualTo(json.readTree(KOREAN_NINE_TWENTY));

        JsonNode solar = json.readTree(ok(send(
                alice,
                HttpMethod.PATCH,
                "/v1/schedules/" + id,
                "{\"startAt\":\"2026-10-30T09:00:00+09:00\",\"endAt\":\"2026-10-30T10:00:00+09:00\",\"lunar\":null}")));
        assertThat(solar.get("lunar").isNull()).isTrue();
        assertThat(count("SELECT COUNT(*) FROM schedule_lunar_dates WHERE schedule_id = ?::uuid", id))
                .isZero();
        assertThat(occurrenceDates(alice, "2027-09-30T15:00:00Z", "2027-11-14T15:00:00Z", id))
                .containsExactly("2027-10-30");
    }

    @Test
    @DisplayName("모임 일정도 음력으로 만들고, 공유 링크 미리보기에도 음력 날이 실린다")
    void teamScheduleAndSharePreviewCarryTheLunarDate() throws Exception {
        ResponseEntity<String> teamCreated = post("/v1/teams", alice, "{\"name\":\"음력모임\",\"color\":\"#FF8A00\"}");
        java.util.regex.Matcher teamId = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"")
                .matcher(created(teamCreated).toString());
        assertThat(teamId.find()).isTrue();
        team = UUID.fromString(teamId.group(1));
        JsonNode row = created(post(
                "/v1/teams/" + team + "/schedules",
                alice,
                "{\"title\":\"할머니 기일\",\"startAt\":\"2026-10-30T00:00:00+09:00\","
                        + "\"endAt\":\"2026-10-31T00:00:00+09:00\",\"allDay\":true,\"timezone\":\"Asia/Seoul\","
                        + "\"recurrence\":\"YEARLY\",\"categoryType\":\"ANNIVERSARY\",\"lunar\":" + KOREAN_NINE_TWENTY
                        + "}"));
        assertThat(row.get("lunar")).isEqualTo(json.readTree(KOREAN_NINE_TWENTY));
        assertThat(occurrenceDates(
                        alice,
                        "2027-09-30T15:00:00Z",
                        "2027-11-14T15:00:00Z",
                        row.get("id").asText()))
                .containsExactly("2027-10-19");

        String personal = created(post("/v1/schedules", alice, schedule("2026-10-30", "YEARLY", KOREAN_NINE_TWENTY)))
                .get("id")
                .asText();
        JsonNode link = created(post("/v1/schedules/" + personal + "/share-links", alice, "{\"role\":\"VIEWER\"}"));
        String url = link.get("url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        JsonNode preview = json.readTree(ok(post("/v1/share-links/resolve", bob, "{\"token\":\"" + token + "\"}")));
        assertThat(preview.get("lunar")).isEqualTo(json.readTree(KOREAN_NINE_TWENTY));
    }

    private static String schedule(String day, String recurrence, String lunar) {
        return "{\"title\":\"음력 엄마 생신\",\"startAt\":\"" + day + "T09:00:00+09:00\",\"endAt\":\"" + day
                + "T10:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"recurrence\":\"" + recurrence
                + "\",\"lunar\":" + lunar + "}";
    }

    /** 그 기간 그 일정의 회차 날짜들(사용자 시간대 서울). */
    private List<String> occurrenceDates(UUID user, String from, String to, String scheduleId) throws Exception {
        List<String> dates = new ArrayList<>();
        for (JsonNode row : rows(ok(get("/v1/schedules/occurrences?from=" + from + "&to=" + to, user)))) {
            if (row.get("id").asText().equals(scheduleId)) {
                dates.add(row.get("occurrenceDate").asText());
            }
        }
        return dates;
    }

    private List<JsonNode> rows(String body) throws Exception {
        List<JsonNode> rows = new ArrayList<>();
        json.readTree(body).forEach(rows::add);
        return rows;
    }

    private JsonNode created(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getBody())
                .isTrue();
        return json.readTree(response.getBody());
    }

    private void assertCode(ResponseEntity<String> response, String code) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).contains("\"code\":\"" + code + "\"");
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private static String ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    private ResponseEntity<String> get(String path, UUID user) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(user)), String.class);
    }

    private ResponseEntity<String> post(String path, UUID user, String body) {
        return send(user, HttpMethod.POST, path, body);
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders bearer(UUID user) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(user).value());
        return headers;
    }
}
