package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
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
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 공지 사진을 <b>올리기 → 다 올림 → 본문에 넣어 저장 → 앱이 덩어리로 읽기</b>까지 실제 HTTP·실제 Postgres로 잇는다. 저장소에는 실제로
 * 올리지 않는다 — 서명은 네트워크 없이 계산되고, 다 올렸다는 알림은 저장소를 묻지 않는다.
 *
 * <p>못 박는 것: 앱이 받는 {@code blocks}의 모양(계약), 다른 사이트 사진이 code와 함께 400인 것, 본문에서 뺀 사진의 묶음이 풀리는 것,
 * 그리고 VIEWER는 올릴 수 없는 것.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
@TestPropertySource(
        properties = {"storage.public-bucket=omnime-public-test", "storage.public-base-url=https://photos.omnime.test"})
class AdminNoticeImageE2ETest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdminTokenIssuer adminTokens;

    private final ObjectMapper json = new ObjectMapper();

    private String operator;
    private String viewer;

    @BeforeEach
    void setUp() {
        operator = token(AdminRole.OPERATOR);
        viewer = token(AdminRole.VIEWER);
    }

    @Test
    void anUploadedImageInTheBodyReachesTheAppAsAnImageBlock() throws Exception {
        JsonNode upload = requestUpload(operator, 1600, 900);
        assertThat(upload.get("uploadUrl").asText()).contains("public/notices/");
        JsonNode image = complete(upload.get("id").asText());
        String url = image.get("url").asText();
        assertThat(url).startsWith("https://photos.omnime.test/public/notices/");

        UUID noticeId = idOf(write("## 새 위젯\\n\\n**길게** 눌러요\\n둘째 줄\\n\\n![위젯 추가](" + url + ")\\n\\n- 작게\\n- 중간"));

        JsonNode blocks = json.readTree(http.getForObject("/v1/notices/" + noticeId, String.class))
                .get("blocks");
        assertThat(blocks).hasSize(4);
        assertThat(blocks.get(0).get("type").asText()).isEqualTo("heading");
        assertThat(blocks.get(0).get("level").asInt()).isEqualTo(1);
        assertThat(blocks.get(1).get("spans").get(0).get("bold").asBoolean()).isTrue();
        assertThat(blocks.get(1).get("spans").get(1).get("text").asText()).isEqualTo(" 눌러요\n둘째 줄");
        assertThat(blocks.get(1).get("spans").get(1).has("link"))
                .as("없는 링크는 빠진다")
                .isFalse();
        assertThat(blocks.get(2).get("type").asText()).isEqualTo("image");
        assertThat(blocks.get(2).get("url").asText()).isEqualTo(url);
        assertThat(blocks.get(2).get("width").asInt()).isEqualTo(1600);
        assertThat(blocks.get(2).get("height").asInt()).isEqualTo(900);
        assertThat(blocks.get(2).get("alt").asText()).isEqualTo("위젯 추가");
        assertThat(blocks.get(3).get("type").asText()).isEqualTo("list");
        assertThat(blocks.get(3).get("ordered").asBoolean()).isFalse();
        assertThat(blocks.get(3).get("items")).hasSize(2);
    }

    @Test
    void aPictureFromAnotherSiteIsRefusedWithItsCode() throws Exception {
        ResponseEntity<String> refused = write("![](https://elsewhere.example/a.png)");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(refused.getBody()).get("code").asText()).isEqualTo("NOTICE_IMAGE_FOREIGN");
    }

    @Test
    void anImageNotYetMarkedUploadedIsUnavailable() throws Exception {
        UUID imageId = UUID.fromString(requestUpload(operator, 10, 10).get("id").asText());
        String url = jdbc.queryForObject("SELECT url FROM notice_images WHERE id = ?", String.class, imageId);

        ResponseEntity<String> refused = write("![](" + url + ")");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(refused.getBody()).get("code").asText()).isEqualTo("NOTICE_IMAGE_UNAVAILABLE");
    }

    @Test
    void takingAnImageOutOfTheBodyReleasesIt() throws Exception {
        String url = complete(requestUpload(operator, 10, 10).get("id").asText())
                .get("url")
                .asText();
        UUID noticeId = idOf(write("![](" + url + ")"));
        assertThat(noticeIdOf(url)).isEqualTo(noticeId);

        ResponseEntity<String> edited = http.exchange(
                "/admin/v1/notices/" + noticeId,
                HttpMethod.PATCH,
                new HttpEntity<>("{\"content\":\"사진 없는 글\"}", jsonHeaders(operator)),
                String.class);

        assertThat(edited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(noticeIdOf(url)).isNull();
    }

    @Test
    void aViewerCannotUploadAndAHeicIsRefused() throws Exception {
        assertThat(requestUploadRaw(viewer, "image/jpeg", 10, 10).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> heic = requestUploadRaw(operator, "image/heic", 10, 10);
        assertThat(heic.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(heic.getBody()).get("code").asText()).isEqualTo("NOTICE_IMAGE_UNSUPPORTED_TYPE");
    }

    private JsonNode requestUpload(String token, int width, int height) throws Exception {
        ResponseEntity<String> response = requestUploadRaw(token, "image/jpeg", width, height);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
    }

    private ResponseEntity<String> requestUploadRaw(String token, String mimeType, int width, int height) {
        String body = """
                {"mimeType":"%s","sizeBytes":2048,"width":%d,"height":%d}
                """
                .formatted(mimeType, width, height);
        return http.exchange(
                "/admin/v1/notice-images", HttpMethod.POST, new HttpEntity<>(body, jsonHeaders(token)), String.class);
    }

    private JsonNode complete(String imageId) throws Exception {
        ResponseEntity<String> response = http.exchange(
                "/admin/v1/notice-images/" + imageId + "/complete",
                HttpMethod.POST,
                new HttpEntity<>(bearer(operator)),
                String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    /** {@code content}는 JSON 문자열 안에 그대로 들어간다. 줄 바꿈은 {@code \\n}으로 적어 넘긴다. */
    private ResponseEntity<String> write(String content) {
        String body =
                """
                {"title":"사진 공지","content":"%s","pinned":false,"publishedAt":"%s"}
                """
                        .formatted(content, NOW.minusSeconds(60));
        return http.exchange(
                "/admin/v1/notices", HttpMethod.POST, new HttpEntity<>(body, jsonHeaders(operator)), String.class);
    }

    private UUID idOf(ResponseEntity<String> created) throws Exception {
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return UUID.fromString(json.readTree(created.getBody()).get("id").asText());
    }

    private UUID noticeIdOf(String url) {
        return jdbc.queryForObject("SELECT notice_id FROM notice_images WHERE url = ?", UUID.class, url);
    }

    private String token(AdminRole role) {
        UUID id = UUID.randomUUID();
        String email = "notice-image-" + id + "@omnime.test";
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, 'ACTIVE')",
                id,
                email,
                role.name());
        return adminTokens
                .issue(new Admin(id, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
