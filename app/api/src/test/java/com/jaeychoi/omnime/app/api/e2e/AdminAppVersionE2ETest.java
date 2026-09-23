package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 콘솔에서 고친 버전 정책이 <b>서버를 다시 띄우지 않고</b> 앱이 묻는 답에 그대로 나가는지를 실제 HTTP · 실제 Postgres로 본다.
 *
 * <p>정책 행은 하나라 시험끼리 나눠 쓴다. 시험마다 처음 값으로 되돌린다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminAppVersionE2ETest {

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

    private UUID operatorId;
    private String operator;
    private String viewer;

    @BeforeEach
    void setUp() {
        String operatorEmail = "version-operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR);
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);
        String viewerEmail = "version-viewer-" + UUID.randomUUID() + "@omnime.test";
        viewer = adminToken(newAdmin(viewerEmail, AdminRole.VIEWER), viewerEmail, AdminRole.VIEWER);
    }

    @AfterEach
    void restore() {
        jdbc.update("UPDATE app_version_policies SET minimum_version = '0.0.0', latest_version = '0.0.0'"
                + " WHERE platform = 'ios'");
    }

    @Test
    @DisplayName("고친 정책이 곧바로 앱이 묻는 답에 나가고, EDIT_APP_VERSION_POLICY가 남는다")
    void anEditedPolicyReachesTheAppAtOnce() throws Exception {
        ResponseEntity<String> edited =
                send(HttpMethod.PUT, "/admin/v1/app-versions/ios", operator, body("1.6", "1.7.0"));

        assertThat(edited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(edited.getBody()).get("minimumVersion").asText())
                .isEqualTo("1.6");
        JsonNode app = json.readTree(
                http.getForEntity("/v1/app-versions/ios", String.class).getBody());
        assertThat(app.get("minimumVersion").asText()).isEqualTo("1.6");
        assertThat(app.get("latestVersion").asText()).isEqualTo("1.7.0");
        assertThat(jdbc.queryForList(
                        "SELECT action FROM admin_audit_logs WHERE admin_id = ?", String.class, operatorId))
                .containsExactly("EDIT_APP_VERSION_POLICY");
    }

    @Test
    @DisplayName("앱은 로그인 없이 묻는다")
    void theAppAsksWithoutSigningIn() {
        assertThat(http.getForEntity("/v1/app-versions/ios", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("VIEWER는 볼 수는 있어도 고칠 수 없다")
    void aViewerCannotEdit() throws Exception {
        ResponseEntity<String> list = send(HttpMethod.GET, "/admin/v1/app-versions", viewer, null);

        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(list.getBody()).get(0).get("platform").asText())
                .isEqualTo("ios");
        assertThat(send(HttpMethod.PUT, "/admin/v1/app-versions/ios", viewer, body("1.6", "1.7"))
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("모양이 틀리거나 최소가 최신보다 높으면 400과 코드를 돌려주고 저장하지 않는다")
    void anInvalidPolicyIsRefused() throws Exception {
        for (String[] values : List.of(new String[] {"v1.6", "1.7"}, new String[] {"1.8", "1.7"})) {
            ResponseEntity<String> refused =
                    send(HttpMethod.PUT, "/admin/v1/app-versions/ios", operator, body(values[0], values[1]));

            assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(json.readTree(refused.getBody()).get("code").asText()).isEqualTo("INVALID_APP_VERSION_POLICY");
        }
        assertThat(jdbc.queryForObject(
                        "SELECT minimum_version FROM app_version_policies WHERE platform = 'ios'", String.class))
                .isEqualTo("0.0.0");
    }

    @Test
    @DisplayName("없는 플랫폼은 404")
    void anUnknownPlatformIsNotFound() {
        assertThat(send(HttpMethod.PUT, "/admin/v1/app-versions/android", operator, body("1.0", "1.0"))
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.getForEntity("/v1/app-versions/android", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static String body(String minimum, String latest) {
        return """
                {"minimumVersion":"%s","latestVersion":"%s"}
                """
                .formatted(minimum, latest);
    }

    private ResponseEntity<String> send(HttpMethod method, String path, String token, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private UUID newAdmin(String email, AdminRole role) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, 'ACTIVE')",
                id,
                email,
                role.name());
        return id;
    }

    private String adminToken(UUID adminId, String email, AdminRole role) {
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }
}
