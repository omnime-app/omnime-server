package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 운영 지표 API 열 개가 세션만이 아니라 관리자 등급을 본다. 등급을 보지 않던 동안 정지된 관리자도 남은 세션으로 지표를 봤다
 * (2026-11-01). 끝점이 하나 늘면 {@link #ENDPOINTS}에 더한다 — 빠뜨린 끝점은 이 시험이 지켜 주지 못한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eadmin"})
class AdminMetricsE2ETest {

    private static final String WINDOW = "?from=2020-01-01T00:00:00Z&to=2020-01-03T00:00:00Z";

    private static final List<String> ENDPOINTS = List.of(
            "/admin/v1/home",
            "/admin/v1/registrations/ai",
            "/admin/v1/registrations/manual",
            "/admin/v1/growth/activation",
            "/admin/v1/usage/active-users",
            "/admin/v1/usage/retention",
            "/admin/v1/ai/cost",
            "/admin/v1/interpretation/quality",
            "/admin/v1/screening",
            "/admin/v1/features");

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

    @Test
    @DisplayName("정지된 관리자는 지표 API 열 개 모두 403이다")
    void suspendedAdminIsForbiddenOnEveryMetricsEndpoint() {
        String token = token(AdminRole.OWNER, AdminStatus.SUSPENDED);
        for (String path : ENDPOINTS) {
            assertThat(status(path, token)).as(path).isEqualTo(HttpStatus.FORBIDDEN);
        }
    }

    @Test
    @DisplayName("VIEWER는 지표 API 열 개를 그대로 읽는다")
    void viewerReadsEveryMetricsEndpoint() {
        String token = token(AdminRole.VIEWER, AdminStatus.ACTIVE);
        for (String path : ENDPOINTS) {
            assertThat(status(path, token)).as(path).isEqualTo(HttpStatus.OK);
        }
    }

    private HttpStatus status(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return HttpStatus.valueOf(http.exchange(path + WINDOW, HttpMethod.GET, new HttpEntity<>(headers), String.class)
                .getStatusCode()
                .value());
    }

    /** 토큰은 ACTIVE로 발급하고 DB 행만 정지로 둔다 — 정지 전에 받은 세션이 남아 있는 경우가 이것이다. */
    private String token(AdminRole role, AdminStatus status) {
        String email = "metrics-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                adminId,
                email,
                role.name(),
                status.name());
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }
}
