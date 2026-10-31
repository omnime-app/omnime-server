package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
 * 콘솔에서 만든 테마가 <b>앱이 받는 목록에 그대로 내려가는지</b>를 실제 HTTP · 실제 Postgres로 본다. 앱을 새로
 * 내지 않고 테마를 더한다는 약속이 이 한 줄에 걸려 있다.
 *
 * <p>테마 이름은 시험마다 새로 짓는다. 컨테이너를 다른 시험과 나눠 써서 같은 이름이면 서로 부딪힌다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminColorThemeE2ETest {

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
    private String themeId;

    @BeforeEach
    void setUp() {
        String operatorEmail = "theme-operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR);
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);
        String viewerEmail = "theme-viewer-" + UUID.randomUUID() + "@omnime.test";
        viewer = adminToken(newAdmin(viewerEmail, AdminRole.VIEWER), viewerEmail, AdminRole.VIEWER);
        themeId = "t" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    @DisplayName("만든 테마가 앱이 받는 목록에 내려가고, 목록 version이 바뀌고, CREATE_COLOR_THEME이 남는다")
    void aCreatedThemeReachesTheApp() throws Exception {
        String before =
                http.getForEntity("/v1/themes", String.class).getHeaders().getETag();

        ResponseEntity<String> created =
                send(HttpMethod.POST, "/admin/v1/themes", operator, body(themeId, "#1F2E40", true));

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(json.readTree(created.getBody()).get("contrastProblems")).isEmpty();
        ResponseEntity<String> list = http.getForEntity("/v1/themes", String.class);
        assertThat(idsOf(json.readTree(list.getBody()).get("themes"))).contains(themeId);
        assertThat(list.getHeaders().getETag()).isNotEqualTo(before);
        assertThat(auditActionsOf(operatorId)).containsExactly("CREATE_COLOR_THEME");
    }

    @Test
    @DisplayName("내리면(published=false) 콘솔에는 남고 앱이 받는 목록에서는 빠진다")
    void anUnpublishedThemeLeavesTheAppListOnly() throws Exception {
        send(HttpMethod.POST, "/admin/v1/themes", operator, body(themeId, "#1F2E40", true));

        ResponseEntity<String> edited =
                send(HttpMethod.PUT, "/admin/v1/themes/" + themeId, operator, body(null, "#1F2E40", false));

        assertThat(edited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(idsOf(json.readTree(
                                http.getForEntity("/v1/themes", String.class).getBody())
                        .get("themes")))
                .doesNotContain(themeId);
        assertThat(idsOf(json.readTree(
                        send(HttpMethod.GET, "/admin/v1/themes", viewer, null).getBody())))
                .contains(themeId);
    }

    @Test
    @DisplayName("글자가 읽히지 않으면 422와 모자란 곳을 돌려주고 저장하지 않는다")
    void anUnreadableThemeIsRefused() throws Exception {
        ResponseEntity<String> refused =
                send(HttpMethod.POST, "/admin/v1/themes", operator, body(themeId, "#C8D2DC", true));

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(json.readTree(refused.getBody()).get("code").asText()).isEqualTo("UNREADABLE_THEME");
        assertThat(json.readTree(refused.getBody()).get("message").asText()).contains("본문 글자");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM color_themes WHERE id = ?", Integer.class, themeId))
                .isZero();
    }

    @Test
    @DisplayName("VIEWER는 볼 수는 있어도 만들 수 없다")
    void aViewerCannotCreate() {
        assertThat(send(HttpMethod.GET, "/admin/v1/themes", viewer, null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(send(HttpMethod.POST, "/admin/v1/themes", viewer, body(themeId, "#1F2E40", true))
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("같은 이름은 409, 없는 테마 고치기는 404")
    void duplicatesAndMissingThemes() {
        send(HttpMethod.POST, "/admin/v1/themes", operator, body(themeId, "#1F2E40", true));

        assertThat(send(HttpMethod.POST, "/admin/v1/themes", operator, body(themeId, "#1F2E40", true))
                        .getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(send(HttpMethod.PUT, "/admin/v1/themes/nope-" + themeId, operator, body(null, "#1F2E40", true))
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    /** SKY와 같은 색에서 본문 글자만 바꿔 쓴다. id가 null이면 고치기 본문이다. */
    private String body(String id, String textPrimary, boolean published) {
        String idField = id == null ? "" : "\"id\":\"" + id + "\",";
        return "{" + idField
                + """
                "name":"OCEAN","brightness":"LIGHT","tier":"FREE","sortOrder":900,"published":%s,
                "colors":{"background":"#F0F6FC","surface":"#FFFFFF","fill":"#DCE9F6","textPrimary":"%s",
                "textSecondary":"#5E7188","textTertiary":"#93A5BA","border":"#D9E5F1","accent":"#2F6FB5",
                "accentPressed":"#245A95","onAccent":"#FFFFFF","holiday":"#C04741","saturday":"#2F6FB5"}}
                """
                        .formatted(published, textPrimary);
    }

    private ResponseEntity<String> send(HttpMethod method, String path, String token, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private static List<String> idsOf(JsonNode rows) {
        List<String> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("id").asText()));
        return ids;
    }

    private List<String> auditActionsOf(UUID adminId) {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at, id",
                String.class,
                adminId);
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
