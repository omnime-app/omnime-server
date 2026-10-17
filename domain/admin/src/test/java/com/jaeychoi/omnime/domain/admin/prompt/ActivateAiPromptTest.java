package com.jaeychoi.omnime.domain.admin.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/** AI 지시문 판을 켜면 모든 사용자의 AI 답이 바뀐다. 실제로 바꾼 것마다 누가 무엇을 켰는지가 남는다. */
class ActivateAiPromptTest {

    private static final Instant NOW = Instant.parse("2026-10-16T00:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final String IP = "203.0.113.7";

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC));

    private boolean changed = true;

    private final AiPromptCatalog catalog = new AiPromptCatalog() {
        @Override
        public List<AdminAiPrompt> list() {
            return List.of();
        }

        @Override
        public AdminAiPromptText text(String key, String version) {
            return new AdminAiPromptText(key, version, 1, "TEXT");
        }

        @Override
        public AdminAiPromptActivation activate(String key, String version, UUID adminId) {
            return new AdminAiPromptActivation(UUID.randomUUID(), key, version, NOW, changed);
        }

        @Override
        public AdminAiPromptActivation rollBack(String key, UUID adminId) {
            return new AdminAiPromptActivation(UUID.randomUUID(), key, "router-1", NOW, true);
        }
    };

    private final ActivateAiPrompt activate = new ActivateAiPrompt(catalog, audit);

    @Test
    void recordsWhoActivatedWhat() {
        AdminAiPromptActivation on = activate.activate(OWNER, "router", "router-2", IP);

        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.ACTIVATE_AI_PROMPT);
            assertThat(log.adminId()).isEqualTo(OWNER);
            assertThat(log.targetId()).isEqualTo(on.id());
            assertThat(log.detail()).isEqualTo("router router-2");
            assertThat(log.ip()).isEqualTo(IP);
        });
    }

    /** 이미 켜진 판을 다시 켜면 아무것도 바뀌지 않았으니 남기지 않는다. */
    @Test
    void recordsNothingWhenNothingChanged() {
        changed = false;

        activate.activate(OWNER, "router", "router-2", IP);

        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void recordsARollBack() {
        activate.rollBack(OWNER, "router", IP);

        assertThat(logs.appended())
                .extracting(AdminAuditLog::action, AdminAuditLog::detail)
                .containsExactly(tuple(AdminAuditAction.ROLL_BACK_AI_PROMPT, "router router-1"));
    }
}
