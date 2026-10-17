package com.jaeychoi.omnime.app.api.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPrompt;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptActivation;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptText;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptVersion;
import com.jaeychoi.omnime.domain.admin.prompt.AiPromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.ActivatePromptVersion;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptRegistry;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersionNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.PromptActivation;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.StoredPromptVersion;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 AI 지시문 창구({@link AiPromptCatalog})를 해석의 지시문 판으로 채운다. {@code domain:admin}은 해석을 모르므로 판 표를 콘솔의
 * 모양으로 옮기는 일을 여기서 한다. 켜기의 규칙은 {@link ActivatePromptVersion}에 있다.
 */
@RequiredArgsConstructor
final class InterpretationAiPromptCatalog implements AiPromptCatalog {

    private final PromptVersions versions;
    private final PromptRegistry registry;
    private final ActivatePromptVersion activate;

    @Override
    public List<AdminAiPrompt> list() {
        registry.registerBundled();
        Map<String, List<StoredPromptVersion>> byKey = new LinkedHashMap<>();
        versions.versions().forEach(stored -> byKey.computeIfAbsent(stored.key(), key -> new ArrayList<>())
                .add(stored));
        List<AdminAiPrompt> prompts = new ArrayList<>();
        byKey.forEach((key, stored) -> {
            List<PromptActivation> history = versions.activations(key);
            PromptActivation on = history.isEmpty() ? null : history.get(0);
            prompts.add(new AdminAiPrompt(
                    key,
                    on == null ? null : on.version(),
                    on == null ? null : on.activatedAt(),
                    on == null ? null : on.activatedBy(),
                    stored.stream()
                            .map(version -> new AdminAiPromptVersion(
                                    version.version(),
                                    version.schema(),
                                    registry.reads(key, version.schema()),
                                    on != null && on.version().equals(version.version()),
                                    version.sha256(),
                                    version.length(),
                                    version.registeredAt(),
                                    version.updatedAt()))
                            .toList()));
        });
        return prompts;
    }

    @Override
    public AdminAiPromptText text(String key, String version) {
        PromptTemplate template =
                versions.find(key, version).orElseThrow(() -> new PromptVersionNotFoundException(key, version));
        return new AdminAiPromptText(template.key(), template.version(), template.schema(), template.text());
    }

    @Override
    public AdminAiPromptActivation activate(String key, String version, UUID adminId) {
        return activation(activate.activate(key, version, adminId));
    }

    @Override
    public AdminAiPromptActivation rollBack(String key, UUID adminId) {
        return activation(activate.rollBack(key, adminId));
    }

    private static AdminAiPromptActivation activation(ActivatePromptVersion.Activated activated) {
        PromptActivation row = activated.activation();
        return new AdminAiPromptActivation(row.id(), row.key(), row.version(), row.activatedAt(), activated.changed());
    }
}
