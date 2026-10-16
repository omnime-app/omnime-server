package com.jaeychoi.omnime.domain.admin.prompt;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * AI 지시문 판을 켜고 되돌린다(OWNER, 2026-10-16 결정 — 모든 사용자의 AI 답이 바뀌는 일이다). 켠 뒤에 감사 로그를 남긴다. 이미 켜진 판을
 * 다시 켜면 아무것도 쓰지 않고 감사 로그도 남기지 않는다.
 */
@RequiredArgsConstructor
public class ActivateAiPrompt {

    static final String TARGET_TYPE = "AI_PROMPT_ACTIVATION";

    private final AiPromptCatalog catalog;
    private final RecordAdminAction audit;

    public AdminAiPromptActivation activate(UUID adminId, String key, String version, String ip) {
        AdminAiPromptActivation activation = catalog.activate(key, version, adminId);
        if (activation.changed()) {
            audit.record(
                    adminId, AdminAuditAction.ACTIVATE_AI_PROMPT, TARGET_TYPE, activation.id(), ip, detail(activation));
        }
        return activation;
    }

    public AdminAiPromptActivation rollBack(UUID adminId, String key, String ip) {
        AdminAiPromptActivation activation = catalog.rollBack(key, adminId);
        audit.record(
                adminId, AdminAuditAction.ROLL_BACK_AI_PROMPT, TARGET_TYPE, activation.id(), ip, detail(activation));
        return activation;
    }

    private static String detail(AdminAiPromptActivation activation) {
        return activation.key() + " " + activation.version();
    }
}
