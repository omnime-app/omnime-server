package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 콘솔의 사용량 초기화를 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 초기화는 한도 구간을 감싸는 빈,
 * 초기화 기록 표, 감사 로그를 함께 지나므로 배선이 하나라도 빠지면 여기서 드러난다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminUserUsageResetE2ETest {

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

    @Autowired
    private AdminTokenIssuer adminTokens;

    private final ObjectMapper json = new ObjectMapper();

    private UUID userId;
    private UUID operatorId;
    private String operator;
    private String viewer;

    /** 계정을 시험마다 새로 만든다. 이 컨테이너를 다른 시험도 나눠 쓰므로 지우지 않고 새 이름을 쓴다. */
    @BeforeEach
    void setUp() {
        userId = newUser();
        String operatorEmail = "operator-" + UUID.randomUUID() + "@omnime.test";
        operatorId = newAdmin(operatorEmail, AdminRole.OPERATOR);
        operator = adminToken(operatorId, operatorEmail, AdminRole.OPERATOR);

        String viewerEmail = "viewer-" + UUID.randomUUID() + "@omnime.test";
        UUID viewerId = newAdmin(viewerEmail, AdminRole.VIEWER);
        viewer = adminToken(viewerId, viewerEmail, AdminRole.VIEWER);
    }

    @Test
    @DisplayName("회원 상세에 이번 달 사용량이 실린다")
    void theDetailCarriesThisMonthsUsage() throws Exception {
        JsonNode detail =
                json.readTree(adminGet("/admin/v1/users/" + userId, operator).getBody());

        JsonNode usage = detail.get("usage");
        assertThat(usage.get("used").asLong()).isZero();
        assertThat(usage.get("limit").asInt()).isPositive();
        assertThat(usage.hasNonNull("resetsAt")).isTrue();
        assertThat(usage.hasNonNull("lastResetAt")).isFalse();
    }

    @Test
    @DisplayName("초기화하면 구간이 그 시각부터 열리고 RESET_USER_USAGE가 남는다")
    void resettingOpensTheCountFromNow() throws Exception {
        ResponseEntity<String> reset = resetUsage(userId, operator);

        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode usage = json.readTree(reset.getBody());
        assertThat(usage.get("used").asLong()).isZero();
        assertThat(usage.get("lastResetAt").asText())
                .isEqualTo(usage.get("periodStartsAt").asText());
        assertThat(auditActionsOf(operatorId)).containsExactly("RESET_USER_USAGE");

        // 앱의 사용량 화면도 감싼 구간을 지난다. 배선이 틀리면 여기서 500이다.
        ResponseEntity<String> mine = http.exchange(
                "/v1/me/usage",
                HttpMethod.GET,
                new HttpEntity<>(bearer(tokenIssuer.issueAccessToken(userId).value())),
                String.class);
        assertThat(mine.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    /** 지표를 보라고 만든 계정이 사용자의 한도를 풀어 줄 수 있으면 안 된다. */
    @Test
    @DisplayName("VIEWER는 초기화할 수 없다")
    void aViewerCannotReset() {
        assertThat(resetUsage(userId, viewer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resetsOf(userId)).isZero();
    }

    @Test
    @DisplayName("탈퇴한 회원은 초기화할 수 없고 상세의 사용량은 비어 있다")
    void aWithdrawnMemberIsNotReset() throws Exception {
        jdbc.update("UPDATE users SET deleted_at = NOW() WHERE id = ?", userId);

        assertThat(resetUsage(userId, operator).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resetsOf(userId)).isZero();

        ResponseEntity<String> detail = adminGet("/admin/v1/users/" + userId, operator);
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(detail.getBody()).hasNonNull("usage")).isFalse();
    }

    @Test
    @DisplayName("없는 회원은 404")
    void aMemberWhoIsNotThereIsNotFound() {
        assertThat(resetUsage(UUID.randomUUID(), operator).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(auditActionsOf(operatorId)).isEmpty();
    }

    private ResponseEntity<String> adminGet(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> resetUsage(UUID memberId, String token) {
        return http.exchange(
                "/admin/v1/users/" + memberId + "/usage/reset",
                HttpMethod.POST,
                new HttpEntity<>(bearer(token)),
                String.class);
    }

    private List<String> auditActionsOf(UUID adminId) {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at", String.class, adminId);
    }

    private int resetsOf(UUID memberId) {
        Integer counted = jdbc.queryForObject(
                "SELECT count(*) FROM interpretation_quota_resets WHERE user_id = ?", Integer.class, memberId);
        return counted == null ? 0 : counted;
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    /** 토큰만 만들면 {@code AuthorizeAdminAccess}가 요청마다 다시 읽는 계정이 없어 403이 된다. */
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

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }
}
