package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jaeychoi.omnime.app.api.controller.RequiresAdminRole;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.domain.admin.snapshot.CollectOpsSnapshot;

/**
 * 관리 API의 등급 검사는 끝점마다가 아니라 {@code AdminRoleInterceptor} 한 자리에서 한다. 이 시험은 등록된 {@code /admin/v1/**}
 * 끝점을 <b>전부</b> 훑는다 — 새 끝점이 생겨도 따로 적지 않아도 지켜진다. 끝점마다 손으로 부르던 때 운영 지표 열 개가 통째로 빠져
 * 정지된 관리자도 지표를 봤다(2026-11-01).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2eadmin"})
class AdminRoleE2ETest {

    /** 보안 체인이 토큰 없이 들이는 둘. 등급 검사도 하지 않는다. */
    private static final List<String> OPEN = List.of("/admin/v1/auth/sign-in", "/admin/v1/auth/sign-out");

    /**
     * {@code VIEWER}보다 높은 등급을 요구하는 끝점. 끝점마다 부르던 검사를 표시로 옮긴 28개(#547)에서 시작했다. 바꾸려면 여기도 고친다 —
     * 표시 하나를 빠뜨리면 그 끝점이 {@code VIEWER}에게 열리는데, 그 실수를 이 목록이 잡는다.
     */
    private static final Map<String, AdminRole> ELEVATED = new TreeMap<>(Map.ofEntries(
            Map.entry("AdminAccountController#list", AdminRole.OWNER),
            Map.entry("AdminAccountController#create", AdminRole.OWNER),
            Map.entry("AdminAccountController#changeRole", AdminRole.OWNER),
            Map.entry("AdminAccountController#suspend", AdminRole.OWNER),
            Map.entry("AdminAccountController#unsuspend", AdminRole.OWNER),
            Map.entry("AdminAiPromptController#activate", AdminRole.OWNER),
            Map.entry("AdminAiPromptController#rollBack", AdminRole.OWNER),
            Map.entry("AdminAppVersionController#edit", AdminRole.OPERATOR),
            Map.entry("AdminAuditLogController#list", AdminRole.OWNER),
            Map.entry("AdminBannedWordController#add", AdminRole.OPERATOR),
            Map.entry("AdminBannedWordController#remove", AdminRole.OPERATOR),
            Map.entry("AdminColorThemeController#create", AdminRole.OPERATOR),
            Map.entry("AdminColorThemeController#edit", AdminRole.OPERATOR),
            Map.entry("AdminInquiryController#answer", AdminRole.OPERATOR),
            Map.entry("AdminMarketingPushController#send", AdminRole.OPERATOR),
            Map.entry("AdminNoticeController#write", AdminRole.OPERATOR),
            Map.entry("AdminNoticeController#edit", AdminRole.OPERATOR),
            Map.entry("AdminNoticeController#delete", AdminRole.OPERATOR),
            Map.entry("AdminNoticeImageController#requestUpload", AdminRole.OPERATOR),
            Map.entry("AdminNoticeImageController#complete", AdminRole.OPERATOR),
            Map.entry("AdminOpsOperatorController#list", AdminRole.OPERATOR),
            Map.entry("AdminOpsOperatorController#link", AdminRole.OPERATOR),
            Map.entry("AdminOpsOperatorController#unlink", AdminRole.OPERATOR),
            Map.entry("AdminReportController#original", AdminRole.OPERATOR),
            Map.entry("AdminReportController#resolve", AdminRole.OPERATOR),
            Map.entry("AdminTeamController#original", AdminRole.OPERATOR),
            Map.entry("AdminTeamController#hide", AdminRole.OPERATOR),
            Map.entry("AdminTeamController#unhide", AdminRole.OPERATOR),
            Map.entry("AdminUserBillingController#grant", AdminRole.OPERATOR),
            Map.entry("AdminUserBillingController#revoke", AdminRole.OPERATOR),
            Map.entry("AdminUserController#resetUsage", AdminRole.OPERATOR),
            Map.entry("AdminUserController#suspend", AdminRole.OPERATOR),
            Map.entry("AdminUserController#unsuspend", AdminRole.OPERATOR)));

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdminTokenIssuer adminTokens;

    @Autowired
    private CollectOpsSnapshot collectOpsSnapshot;

    @Test
    @DisplayName("정지된 관리자는 열린 둘을 빼고 모든 관리 API에서 403이다")
    void suspendedAdminIsForbiddenEverywhere() throws Exception {
        String token = token(AdminRole.OWNER, AdminStatus.SUSPENDED);
        List<Endpoint> endpoints = adminEndpoints();
        assertThat(endpoints).hasSizeGreaterThan(60);
        for (Endpoint endpoint : endpoints) {
            assertThat(status(endpoint, token)).as(endpoint.toString()).isEqualTo(403);
        }
    }

    @Test
    @DisplayName("VIEWER보다 높은 등급의 끝점은 표시대로이고, VIEWER에게 403이다")
    void elevatedEndpointsRefuseAViewer() throws Exception {
        Map<String, AdminRole> marked = new TreeMap<>();
        for (Endpoint endpoint : adminEndpoints()) {
            if (endpoint.required() != AdminRole.VIEWER) {
                marked.put(endpoint.handler(), endpoint.required());
            }
        }
        assertThat(marked).isEqualTo(ELEVATED);

        String viewer = token(AdminRole.VIEWER, AdminStatus.ACTIVE);
        for (Endpoint endpoint : adminEndpoints()) {
            if (endpoint.required() != AdminRole.VIEWER) {
                assertThat(status(endpoint, viewer)).as(endpoint.toString()).isEqualTo(403);
            }
        }
    }

    @Test
    @DisplayName("VIEWER는 수집기가 만든 운영 상태판과 추세를 본다 — Redis·DB·프로세스 셋이 다 실린다")
    void viewerSeesTheCollectedOpsSnapshot() throws Exception {
        collectOpsSnapshot.collect();
        String viewer = token(AdminRole.VIEWER, AdminStatus.ACTIVE);

        mockMvc.perform(get("/admin/v1/ops/snapshot").header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(jsonPath("$.now").isString())
                .andExpect(jsonPath("$.snapshot.capturedAt").isString())
                .andExpect(jsonPath("$.snapshot.redis.interpretationJobs").isNumber())
                .andExpect(jsonPath("$.snapshot.redis.workerLocks.length()").value(5))
                .andExpect(jsonPath("$.snapshot.database.interpretationJobs.pending")
                        .isNumber())
                .andExpect(jsonPath("$.snapshot.process.liveThreads").isNumber());
        mockMvc.perform(get("/admin/v1/ops/snapshot/trend").header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(jsonPath("$.buckets[0].peaks['interpretationJobs.pending']")
                        .isNumber());
    }

    private List<Endpoint> adminEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry :
                mappings.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            for (String path : entry.getKey().getPatternValues()) {
                if (!path.startsWith("/admin/v1/") || OPEN.contains(path)) {
                    continue;
                }
                for (RequestMethod method : entry.getKey().getMethodsCondition().getMethods()) {
                    endpoints.add(new Endpoint(
                            HttpMethod.valueOf(method.name()),
                            path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString()),
                            handler.getBeanType().getSimpleName() + "#"
                                    + handler.getMethod().getName(),
                            required(handler)));
                }
            }
        }
        return endpoints;
    }

    private static AdminRole required(HandlerMethod handler) {
        RequiresAdminRole onMethod =
                AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), RequiresAdminRole.class);
        if (onMethod != null) {
            return onMethod.value();
        }
        RequiresAdminRole onType =
                AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), RequiresAdminRole.class);
        return onType != null ? onType.value() : AdminRole.VIEWER;
    }

    private int status(Endpoint endpoint, String token) throws Exception {
        return mockMvc.perform(request(endpoint.method(), endpoint.path())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    /** 토큰은 ACTIVE로 발급하고 DB 행만 정한 상태로 둔다 — 정지 전에 받은 세션이 남아 있는 경우가 이것이다. */
    private String token(AdminRole role, AdminStatus status) {
        String email = "role-" + UUID.randomUUID() + "@omnime.test";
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

    private record Endpoint(HttpMethod method, String path, String handler, AdminRole required) {}
}
