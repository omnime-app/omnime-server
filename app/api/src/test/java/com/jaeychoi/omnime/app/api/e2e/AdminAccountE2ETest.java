package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
 * 콘솔의 관리자 계정 화면을 <b>실제 HTTP · 실제 Postgres</b>로 두드린다. 서버가 막는 규칙(OWNER만, 자기 자신, 동시에 서로 강등)과, 정지·강등이
 * <b>이미 받은 세션</b>에 바로 먹는지를 본다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminAccountE2ETest {

    private static final String PASSWORD = "e2e-initial-password-1";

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

    private UUID ownerId;
    private String owner;

    @BeforeEach
    void setUp() {
        ownerId = newAdmin(AdminRole.OWNER, AdminStatus.ACTIVE);
        owner = token(ownerId, AdminRole.OWNER);
    }

    @Test
    @DisplayName("OWNER가 만든 계정은 그 비밀번호로 로그인하고, 목록·응답 어디에도 해시가 없고, 감사 로그에는 역할만 남는다")
    void anOwnerCreatesAnAccountThatCanSignIn() throws Exception {
        String email = "made-" + UUID.randomUUID() + "@omnime.test";

        ResponseEntity<String> created = post(
                "/admin/v1/admins",
                Map.of("email", email.toUpperCase(), "password", PASSWORD, "role", "OPERATOR"),
                owner);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = json.readTree(created.getBody());
        UUID id = UUID.fromString(body.get("id").asText());
        assertThat(body.get("email").asText()).isEqualTo(email);
        assertThat(body.get("role").asText()).isEqualTo("OPERATOR");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(body.get("lastSignedInAt").isNull()).isTrue();
        assertThat(created.getBody()).doesNotContain("password").doesNotContain("hash");

        ResponseEntity<String> list = get("/admin/v1/admins", owner);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody())
                .contains(id.toString())
                .doesNotContain("password")
                .doesNotContain("$2a$");

        assertThat(signIn(email, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("SELECT password_hash FROM admins WHERE id = ?", String.class, id))
                .startsWith("$2")
                .doesNotContain(PASSWORD);
        assertThat(jdbc.queryForList(
                        "SELECT action, target_type, detail FROM admin_audit_logs WHERE admin_id = ? AND target_id = ?",
                        ownerId,
                        id))
                .containsExactly(
                        Map.of("action", "MANAGE_ADMIN", "target_type", "admin", "detail", "create role=OPERATOR"));
    }

    @Test
    @DisplayName("같은 이메일은 409, 짧은 비밀번호는 400 — 오류 응답에 비밀번호가 실리지 않는다")
    void creatingRefusesTakenEmailsAndShortPasswords() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@omnime.test";
        post("/admin/v1/admins", Map.of("email", email, "password", PASSWORD, "role", "VIEWER"), owner);

        ResponseEntity<String> taken =
                post("/admin/v1/admins", Map.of("email", email, "password", PASSWORD, "role", "VIEWER"), owner);
        ResponseEntity<String> weak = post(
                "/admin/v1/admins",
                Map.of(
                        "email",
                        "weak-" + UUID.randomUUID() + "@omnime.test",
                        "password",
                        "tooshort-1",
                        "role",
                        "VIEWER"),
                owner);

        assertThat(taken.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(codeOf(taken)).isEqualTo("ADMIN_EMAIL_TAKEN");
        assertThat(taken.getBody()).doesNotContain(email);
        assertThat(weak.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(codeOf(weak)).isEqualTo("ADMIN_PASSWORD_INVALID");
        assertThat(weak.getBody()).doesNotContain("tooshort-1");
    }

    @Test
    @DisplayName("OPERATOR·VIEWER는 다섯 끝점 모두 403이고 아무것도 바뀌지 않는다")
    void onlyOwnersManageAdmins() {
        UUID target = newAdmin(AdminRole.VIEWER, AdminStatus.ACTIVE);
        for (AdminRole role : List.of(AdminRole.OPERATOR, AdminRole.VIEWER)) {
            String token = token(newAdmin(role, AdminStatus.ACTIVE), role);

            assertThat(get("/admin/v1/admins", token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(post(
                                    "/admin/v1/admins",
                                    Map.of(
                                            "email",
                                            "no-" + UUID.randomUUID() + "@omnime.test",
                                            "password",
                                            PASSWORD,
                                            "role",
                                            "OWNER"),
                                    token)
                            .getStatusCode())
                    .isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(putRole(target, "OWNER", token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(suspension(target, HttpMethod.PUT, token).getStatusCode())
                    .isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(suspension(target, HttpMethod.DELETE, token).getStatusCode())
                    .isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(roleOf(target)).isEqualTo("VIEWER");
        assertThat(statusOf(target)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("정지하면 이미 받은 세션이 다음 요청부터 403이고 로그인도 막히며, 풀면 다시 들어온다")
    void suspendingCutsTheExistingSession() throws Exception {
        String email = "victim-" + UUID.randomUUID() + "@omnime.test";
        JsonNode made = json.readTree(
                post("/admin/v1/admins", Map.of("email", email, "password", PASSWORD, "role", "OPERATOR"), owner)
                        .getBody());
        UUID id = UUID.fromString(made.get("id").asText());
        String session = token(id, AdminRole.OPERATOR);
        assertThat(get("/admin/v1/auth/session", session).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> suspended = suspension(id, HttpMethod.PUT, owner);

        assertThat(suspended.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(suspended.getBody()).get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(get("/admin/v1/auth/session", session).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/admin/v1/ops/operators", session).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(signIn(email, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> back = suspension(id, HttpMethod.DELETE, owner);

        assertThat(json.readTree(back.getBody()).get("role").asText()).isEqualTo("OPERATOR");
        assertThat(get("/admin/v1/auth/session", session).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForList(
                        "SELECT detail FROM admin_audit_logs WHERE admin_id = ? AND target_id = ? ORDER BY created_at, id",
                        String.class,
                        ownerId,
                        id))
                .containsExactly("create role=OPERATOR", "status=ACTIVE->SUSPENDED", "status=SUSPENDED->ACTIVE");
    }

    @Test
    @DisplayName("강등은 그 사람의 다음 요청부터 먹는다 — 토큰에 적힌 OWNER는 믿지 않는다")
    void demotionTakesEffectOnTheNextRequest() throws Exception {
        UUID other = newAdmin(AdminRole.OWNER, AdminStatus.ACTIVE);
        String otherSession = token(other, AdminRole.OWNER);
        assertThat(get("/admin/v1/admins", otherSession).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> changed = putRole(other, "VIEWER", owner);

        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(changed.getBody()).get("role").asText()).isEqualTo("VIEWER");
        assertThat(get("/admin/v1/admins", otherSession).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json.readTree(get("/admin/v1/auth/session", otherSession).getBody())
                        .get("role")
                        .asText())
                .isEqualTo("VIEWER");
    }

    @Test
    @DisplayName("자기 자신은 강등·정지하지 못하고(400), 없는 계정은 404다")
    void selfChangesAndUnknownTargetsAreRefused() throws Exception {
        ResponseEntity<String> demoteSelf = putRole(ownerId, "VIEWER", owner);
        ResponseEntity<String> suspendSelf = suspension(ownerId, HttpMethod.PUT, owner);
        ResponseEntity<String> unknown = putRole(UUID.randomUUID(), "VIEWER", owner);

        assertThat(demoteSelf.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(codeOf(demoteSelf)).isEqualTo("ADMIN_SELF_CHANGE");
        assertThat(suspendSelf.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(codeOf(suspendSelf)).isEqualTo("ADMIN_SELF_CHANGE");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(codeOf(unknown)).isEqualTo("ADMIN_NOT_FOUND");
        assertThat(roleOf(ownerId)).isEqualTo("OWNER");
        assertThat(statusOf(ownerId)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("두 OWNER가 같은 순간에 서로를 강등·정지해도 둘 중 하나는 활성 OWNER로 남는다")
    void racingOwnersNeverLeaveBothDemoted() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                UUID a = newAdmin(AdminRole.OWNER, AdminStatus.ACTIVE);
                UUID b = newAdmin(AdminRole.OWNER, AdminStatus.ACTIVE);
                String tokenA = token(a, AdminRole.OWNER);
                String tokenB = token(b, AdminRole.OWNER);
                CountDownLatch start = new CountDownLatch(1);
                boolean suspendInstead = round % 2 == 1;

                CompletableFuture<ResponseEntity<String>> first = CompletableFuture.supplyAsync(
                        () -> {
                            await(start);
                            return suspendInstead
                                    ? suspension(b, HttpMethod.PUT, tokenA)
                                    : putRole(b, "OPERATOR", tokenA);
                        },
                        pool);
                CompletableFuture<ResponseEntity<String>> second = CompletableFuture.supplyAsync(
                        () -> {
                            await(start);
                            return suspendInstead
                                    ? suspension(a, HttpMethod.PUT, tokenB)
                                    : putRole(a, "OPERATOR", tokenB);
                        },
                        pool);
                start.countDown();
                List<HttpStatus> statuses = List.of(
                        HttpStatus.valueOf(
                                first.get(30, TimeUnit.SECONDS).getStatusCode().value()),
                        HttpStatus.valueOf(
                                second.get(30, TimeUnit.SECONDS).getStatusCode().value()));

                assertThat(statuses)
                        .as("round " + round)
                        .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.FORBIDDEN);
                Integer stillOwners = jdbc.queryForObject(
                        "SELECT count(*) FROM admins WHERE id IN (?, ?) AND role = 'OWNER' AND status = 'ACTIVE'",
                        Integer.class,
                        a,
                        b);
                assertThat(stillOwners).as("round " + round).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch start) {
        try {
            start.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private ResponseEntity<String> get(String path, String token) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> post(String path, Map<String, String> body, String token) {
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(jsonOf(body), jsonBearer(token)), String.class);
    }

    private ResponseEntity<String> putRole(UUID adminId, String role, String token) {
        return http.exchange(
                "/admin/v1/admins/" + adminId + "/role",
                HttpMethod.PUT,
                new HttpEntity<>(jsonOf(Map.of("role", role)), jsonBearer(token)),
                String.class);
    }

    private ResponseEntity<String> suspension(UUID adminId, HttpMethod method, String token) {
        return http.exchange(
                "/admin/v1/admins/" + adminId + "/suspension", method, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> signIn(String email, String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(
                "/admin/v1/auth/sign-in",
                HttpMethod.POST,
                new HttpEntity<>(jsonOf(Map.of("email", email, "password", password)), headers),
                String.class);
    }

    private String jsonOf(Map<String, String> body) {
        try {
            return json.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String codeOf(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    private String roleOf(UUID id) {
        return jdbc.queryForObject("SELECT role FROM admins WHERE id = ?", String.class, id);
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM admins WHERE id = ?", String.class, id);
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private static HttpHeaders jsonBearer(String token) {
        HttpHeaders headers = bearer(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private UUID newAdmin(AdminRole role, AdminStatus status) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                id,
                "acct-" + id + "@omnime.test",
                role.name(),
                status.name());
        return id;
    }

    /** 토큰은 늘 ACTIVE로 발급한다 — 그 뒤에 DB 행이 바뀐 경우가 "이미 받은 세션"이다. */
    private String token(UUID id, AdminRole role) {
        return adminTokens
                .issue(new Admin(id, "acct-" + id + "@omnime.test", "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }
}
