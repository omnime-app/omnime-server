package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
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

import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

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

    private static String encode(String text) {
        return java.net.URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private ResponseEntity<String> post(UUID userId, String json) {
        return http.exchange("/v1/schedules", HttpMethod.POST, new HttpEntity<>(json, authed(userId)), String.class);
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
