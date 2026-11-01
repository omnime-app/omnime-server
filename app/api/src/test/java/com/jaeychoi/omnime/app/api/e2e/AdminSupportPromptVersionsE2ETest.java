package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptRegistry;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions;

/**
 * 문의·신고 에이전트 지시문이 다른 지시문과 같은 판 창구({@code /admin/v1/ai/prompts})에 실린다 — 목록·글(차이 보기의 재료)·켜기·되돌리기.
 * 켜고 되돌리는 것은 다른 지시문과 같은 OWNER만이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2eadmin"})
class AdminSupportPromptVersionsE2ETest {

    private static final String KEY = "support-inquiry";
    private static final String FIRST = "support-inquiry-2026-10-28";

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdminTokenIssuer adminTokens;

    @Autowired
    private PromptVersions promptVersions;

    @Autowired
    private PromptRegistry promptRegistry;

    @Test
    @DisplayName("문의·신고 지시문 셋이 판 목록에 첫 판으로 켜져 있고, 글은 실린 글 그대로다")
    void listsTheSupportPromptsWithTheirFirstVersionsActive() throws Exception {
        String viewer = token(AdminRole.VIEWER);
        PromptTemplate bundled = PromptCatalog.bundled().find(KEY).orElseThrow();

        mockMvc.perform(get("/admin/v1/ai/prompts").header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'support-inquiry')].activeVersion")
                        .value(FIRST))
                .andExpect(jsonPath("$[?(@.key == 'support-investigate')].activeVersion")
                        .value("support-investigate-2026-10-28"))
                .andExpect(
                        jsonPath("$[?(@.key == 'support-alert')].activeVersion").value("support-alert-2026-10-28"))
                .andExpect(jsonPath("$[?(@.key == 'support-inquiry')].versions[0].sha256")
                        .value(bundled.sha256()));
        mockMvc.perform(get("/admin/v1/ai/prompts/{key}/versions/{version}", KEY, FIRST)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value(bundled.text()));
    }

    @Test
    @DisplayName("OWNER가 다른 판을 켜면 지시문이 따라가고, 되돌리면 첫 판으로 돌아온다 — OPERATOR는 켜지 못한다")
    void ownerActivatesAndRollsBackASupportPrompt() throws Exception {
        String second = "support-inquiry-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        promptVersions.register(new PromptTemplate(KEY, second, 1, "시험용 다른 판"), Instant.now());
        String body = "{\"version\":\"" + second + "\"}";
        try {
            mockMvc.perform(post("/admin/v1/ai/prompts/{key}/activations", KEY)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(AdminRole.OPERATOR))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isForbidden());

            String owner = token(AdminRole.OWNER);
            mockMvc.perform(post("/admin/v1/ai/prompts/{key}/activations", KEY)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.version").value(second));
            assertThat(promptRegistry.current().version(KEY)).isEqualTo(second);
            assertThat(promptRegistry.current().text(KEY)).isEqualTo("시험용 다른 판");

            mockMvc.perform(post("/admin/v1/ai/prompts/{key}/rollback", KEY)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.version").value(FIRST));
            assertThat(promptRegistry.current().version(KEY)).isEqualTo(FIRST);
        } finally {
            jdbc.update("DELETE FROM ai_prompt_activations WHERE prompt_key = ? AND version = ?", KEY, second);
            jdbc.update("DELETE FROM ai_prompt_versions WHERE prompt_key = ? AND version = ?", KEY, second);
            promptRegistry.invalidate();
        }
    }

    private String token(AdminRole role) {
        String email = "support-prompt-" + UUID.randomUUID() + "@omnime.test";
        UUID adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                adminId,
                email,
                role.name(),
                AdminStatus.ACTIVE.name());
        return adminTokens
                .issue(new Admin(adminId, email, "x", role, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }
}
