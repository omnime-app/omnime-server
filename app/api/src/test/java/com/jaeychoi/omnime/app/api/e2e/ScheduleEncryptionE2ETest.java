package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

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
 * <b>HTTP로 넣은 글이 DB에서는 암호문이고, HTTP로 꺼내면 다시 읽히는가.</b>
 *
 * <p>경계 시험(persistence)이 어댑터까지는 증명하지만, <b>실제 앱 컨텍스트가 열쇠를 물고 뜨는지</b>와
 * <b>응답까지 글이 살아 돌아오는지</b>는 여기서만 확인된다. 슬라이스는 시험용 설정으로 컨버터를
 * 넣어 주므로, 운영과 같은 조립으로 도는 자리가 하나는 있어야 한다.
 *
 * <p>확인은 <b>두 방향을 동시에</b> 한다 — 응답에 평문이 있고, 같은 행의 컬럼에는 없다. 한쪽만 보면
 * "잠갔는데 못 읽는" 것과 "읽히는데 안 잠긴" 것을 가릴 수 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2ewithdraw"})
@Import(WithdrawE2EConfig.class)
class ScheduleEncryptionE2ETest {

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Test
    @DisplayName("HTTP로 넣은 제목·설명·장소가 DB에서는 암호문이고, 다시 꺼내면 그대로 읽힌다")
    void textGoesInSealedAndComesBackReadable() {
        UUID userId = newUser();
        try {
            ResponseEntity<String> created = post(
                    userId,
                    """
                    {"title":"산부인과 진료","description":"보험증 챙기기","location":"3층 접수처",
                     "startAt":"2026-10-01T09:00:00+09:00","endAt":"2026-10-01T10:00:00+09:00",
                     "allDay":false,"timezone":"Asia/Seoul"}
                    """);

            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(created.getBody())
                    .as("응답은 사람이 읽는 값이다")
                    .contains("산부인과 진료")
                    .contains("보험증 챙기기")
                    .contains("3층 접수처");

            assertThat(rawColumn(userId, "title_enc"))
                    .as("같은 행의 컬럼에는 평문이 없어야 한다 — 이것이 잠근 까닭이다")
                    .doesNotContain("산부인과");
            assertThat(rawColumn(userId, "description_enc")).doesNotContain("보험증");
            assertThat(rawColumn(userId, "location_enc")).doesNotContain("접수처");

            assertThat(keyVersion(userId)).as("열쇠 번호가 봉투에 적혀 있어야 나중에 갈 수 있다").isEqualTo(1);

            assertThat(get(userId, "/v1/schedules/search?text=" + encode("산부인과"))
                            .getBody())
                    .as("잠근 뒤에도 검색이 살아 있어야 한다 — SQL이 아니라 서버가 거른다")
                    .contains("산부인과 진료");

            assertThat(get(userId, "/v1/schedules/search?text=" + encode("접수처")).getBody())
                    .as("장소로도 걸린다")
                    .contains("산부인과 진료");
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("일정 조율 상세의 내 일정(myBusy)에도 잠근 제목이 풀려서 실린다")
    void busyTitleInATimePollComesBackReadable() throws Exception {
        UUID userId = newUser();
        String team = null;
        try {
            LocalDate day = LocalDate.now(SEOUL).plusDays(10);
            assertThat(post(
                                    userId,
                                    """
                                    {"title":"산부인과 진료","startAt":"%sT19:00:00+09:00","endAt":"%sT20:00:00+09:00",
                                     "allDay":false,"timezone":"Asia/Seoul"}
                                    """
                                            .formatted(day, day))
                            .getStatusCode())
                    .isEqualTo(HttpStatus.CREATED);
            team = json.readTree(post(
                                    userId,
                                    "/v1/teams",
                                    "{\"name\": \"암호 확인팀\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                            .getBody())
                    .at("/team/id")
                    .asText();
            ResponseEntity<String> poll = post(
                    userId,
                    "/v1/teams/" + team + "/time-polls",
                    """
                    {"title": "회식", "categoryType": "PLAIN", "audience": "ALL", "unit": "TIME", "dateMode": "DATES",
                     "dates": ["%s"], "windowStart": "18:00", "windowEnd": "22:00", "durationMinutes": 60,
                     "timezone": "Asia/Seoul", "myAnswer": {"slotStarts": ["%sT18:00:00+09:00"]}}
                    """
                            .formatted(day, day));
            assertThat(poll.getStatusCode()).as(poll.getBody()).isEqualTo(HttpStatus.CREATED);

            JsonNode busy = json.readTree(get(
                                    userId,
                                    "/v1/time-polls/"
                                            + json.readTree(poll.getBody())
                                                    .get("id")
                                                    .asText())
                            .getBody())
                    .get("myBusy");

            assertThat(busy).hasSize(1);
            assertThat(busy.get(0).get("title").asText()).isEqualTo("산부인과 진료");
            assertThat(rawColumn(userId, "title_enc")).doesNotContain("산부인과");
        } finally {
            if (team != null) {
                TeamCleanup.delete(jdbc, "id = ?::uuid", team);
            }
            purge(userId);
        }
    }

    @Test
    @DisplayName("일정 조율을 다시 물으면 새 조율 이름은 잠기고, 옛 조율은 같은 트랜잭션에서 조용히 닫힌다")
    void askingAgainSealsTheNewTitleAndClosesTheOldPollInTheSameTransaction() throws Exception {
        UUID userId = newUser();
        String team = null;
        try {
            LocalDate day = LocalDate.now(SEOUL).plusDays(10);
            team = json.readTree(post(
                                    userId,
                                    "/v1/teams",
                                    "{\"name\": \"다시 묻기팀\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                            .getBody())
                    .at("/team/id")
                    .asText();
            String poll =
                    """
                    {"title": "회식", "categoryType": "PLAIN", "audience": "ALL", "unit": "TIME", "dateMode": "DATES",
                     "dates": ["%s"], "windowStart": "18:00", "windowEnd": "22:00", "durationMinutes": 60,
                     "timezone": "Asia/Seoul", "myAnswer": {"slotStarts": ["%sT%s+09:00"]}%s}
                    """;
            ResponseEntity<String> first =
                    post(userId, "/v1/teams/" + team + "/time-polls", poll.formatted(day, day, "18:00:00", ""));
            assertThat(first.getStatusCode()).as(first.getBody()).isEqualTo(HttpStatus.CREATED);
            String old = json.readTree(first.getBody()).get("id").asText();
            assertThat(json.readTree(first.getBody()).get("status").asText())
                    .as("혼자 모임이라 만들자마자 마감")
                    .isEqualTo("CLOSED");
            String replacing = ", \"replacesPollId\": \"" + old + "\"";

            ResponseEntity<String> refused = post(
                    userId,
                    "/v1/teams/" + team + "/time-polls",
                    poll.formatted(day.plusDays(1), day.plusDays(1), "23:00:00", replacing));
            assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(pollRow(old)).as("새 조율이 실패하면 옛 조율도 그대로").containsExactly("CLOSED", "ALL_ANSWERED");

            ResponseEntity<String> again = post(
                    userId,
                    "/v1/teams/" + team + "/time-polls",
                    poll.formatted(day.plusDays(1), day.plusDays(1), "18:00:00", replacing));
            assertThat(again.getStatusCode()).as(again.getBody()).isEqualTo(HttpStatus.CREATED);
            assertThat(again.getBody()).contains("회식");
            assertThat(pollRow(old)).containsExactly("CANCELED", "REPLACED");
            byte[] sealed = jdbc.queryForObject(
                    "SELECT title_enc FROM team_time_polls WHERE id = ?::uuid",
                    byte[].class,
                    json.readTree(again.getBody()).get("id").asText());
            assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("회식");

            ResponseEntity<String> twice = post(
                    userId,
                    "/v1/teams/" + team + "/time-polls",
                    poll.formatted(day.plusDays(2), day.plusDays(2), "18:00:00", replacing));
            assertThat(twice.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(twice.getBody()).contains("TIME_POLL_REPLACE_INVALID");
        } finally {
            if (team != null) {
                TeamCleanup.delete(jdbc, "id = ?::uuid", team);
            }
            purge(userId);
        }
    }

    private java.util.List<String> pollRow(String pollId) {
        return jdbc.queryForObject(
                "SELECT status, close_reason FROM team_time_polls WHERE id = ?::uuid",
                (rs, row) -> java.util.Arrays.asList(rs.getString(1), rs.getString(2)),
                pollId);
    }

    private static String encode(String text) {
        return java.net.URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private ResponseEntity<String> post(UUID userId, String body) {
        return post(userId, "/v1/schedules", body);
    }

    private ResponseEntity<String> post(UUID userId, String path, String body) {
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, authed(userId)), String.class);
    }

    private ResponseEntity<String> get(UUID userId, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(authed(userId)), String.class);
    }

    private HttpHeaders authed(UUID userId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    /** 컬럼을 <b>바이트 그대로</b> 읽는다. 무엇이 적혔는지가 이 시험이 보려는 것이다. */
    private String rawColumn(UUID userId, String column) {
        byte[] sealed =
                jdbc.queryForObject("SELECT " + column + " FROM schedules WHERE user_id = ?", byte[].class, userId);
        assertThat(sealed).as(column + " 가 비어 있다 — 잠기지 않았다는 뜻이다").isNotNull();
        return new String(sealed, StandardCharsets.UTF_8);
    }

    private Integer keyVersion(UUID userId) {
        return jdbc.queryForObject(
                "SELECT get_byte(title_enc, 1) FROM schedules WHERE user_id = ?", Integer.class, userId);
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

    private void purge(UUID userId) {
        jdbc.update("DELETE FROM schedules WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }
}
