package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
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
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 콘솔의 회원 결제를 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 권한을 주면 앱이 읽는 요금제까지 바뀌어야
 * 하므로, 권한 표·요금제 판정·감사 로그·앱 API의 배선이 하나라도 빠지면 여기서 드러난다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminUserBillingE2ETest {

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
    @DisplayName("아무것도 사지 않은 회원은 무료이고 거래·권한·알림이 비어 있다")
    void aMemberWithoutPurchasesIsFree() throws Exception {
        JsonNode billing = json.readTree(billingOf(userId, viewer).getBody());

        assertThat(billing.get("plan").asText()).isEqualTo("free");
        assertThat(billing.get("source").asText()).isEqualTo("DEFAULT");
        assertThat(billing.get("purchases")).isEmpty();
        assertThat(billing.get("grants")).isEmpty();
        assertThat(billing.get("notifications")).isEmpty();
    }

    @Test
    @DisplayName("Plus를 주면 앱이 읽는 요금제가 바뀌고 GRANT_ENTITLEMENT가 남는다; 거두면 되돌아간다")
    void grantingPlusReachesTheAppAndRevokingTakesItBack() throws Exception {
        Instant endsAt = Instant.now().plus(Duration.ofDays(7));
        ResponseEntity<String> granted = grant(userId, operator, "PLUS", endsAt, "결제 반영 지연 보상");

        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode billing = json.readTree(granted.getBody());
        assertThat(billing.get("plan").asText()).isEqualTo("plus");
        assertThat(billing.get("source").asText()).isEqualTo("GRANT");
        assertThat(billing.get("grants").get(0).get("reason").asText()).isEqualTo("결제 반영 지연 보상");
        assertThat(planSeenByTheApp()).isEqualTo("plus");
        assertThat(auditActionsOf(operatorId)).containsExactly("GRANT_ENTITLEMENT");

        String grantId = billing.get("grants").get(0).get("id").asText();
        ResponseEntity<String> revoked = http.exchange(
                "/admin/v1/users/" + userId + "/billing/grants/" + grantId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearer(operator)),
                String.class);

        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(revoked.getBody()).get("plan").asText()).isEqualTo("free");
        assertThat(planSeenByTheApp()).isEqualTo("free");
        assertThat(auditActionsOf(operatorId)).containsExactly("GRANT_ENTITLEMENT", "REVOKE_ENTITLEMENT");
    }

    /** 지표를 보라고 만든 계정이 돈을 받지 않고 유료 기능을 열 수 있으면 안 된다. */
    @Test
    @DisplayName("VIEWER는 권한을 줄 수 없다")
    void aViewerCannotGrant() {
        assertThat(grant(userId, viewer, "PLUS", Instant.now().plus(Duration.ofDays(7)), "보상")
                        .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("1년을 넘기거나 이유가 없으면 400, 없는 회원이면 404")
    void refusesWhatCannotBeGiven() {
        assertThat(grant(userId, operator, "PLUS", Instant.now().plus(Duration.ofDays(400)), "보상")
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(grant(userId, operator, "GOLD", Instant.now().plus(Duration.ofDays(7)), "보상")
                        .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(grant(UUID.randomUUID(), operator, "PLUS", Instant.now().plus(Duration.ofDays(7)), "보상")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(auditActionsOf(operatorId)).isEmpty();
    }

    private String planSeenByTheApp() throws Exception {
        ResponseEntity<String> plan = http.exchange(
                "/v1/me/plan",
                HttpMethod.GET,
                new HttpEntity<>(bearer(tokenIssuer.issueAccessToken(userId).value())),
                String.class);
        assertThat(plan.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(plan.getBody()).get("plan").asText();
    }

    private ResponseEntity<String> billingOf(UUID memberId, String token) {
        return http.exchange(
                "/admin/v1/users/" + memberId + "/billing",
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                String.class);
    }

    private ResponseEntity<String> grant(
            UUID memberId, String token, String entitlement, Instant endsAt, String reason) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body =
                "{\"entitlement\":\"%s\",\"endsAt\":\"%s\",\"reason\":\"%s\"}".formatted(entitlement, endsAt, reason);
        return http.exchange(
                "/admin/v1/users/" + memberId + "/billing/grants",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class);
    }

    private List<String> auditActionsOf(UUID adminId) {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at", String.class, adminId);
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
