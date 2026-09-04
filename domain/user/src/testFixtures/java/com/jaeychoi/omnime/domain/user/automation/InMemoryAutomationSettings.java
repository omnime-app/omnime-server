package com.jaeychoi.omnime.domain.user.automation;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 사용자당 한 벌만 남는 자동화 설정. 실제 어댑터처럼 저장이 이전 값을 덮어쓴다. */
public final class InMemoryAutomationSettings implements AutomationSettingsRepository {

    private final Map<UUID, AutomationSettings> stored = new HashMap<>();

    @Override
    public Optional<AutomationSettings> findByUserId(UUID userId) {
        return Optional.ofNullable(stored.get(userId));
    }

    @Override
    public AutomationSettings save(AutomationSettings settings) {
        stored.put(settings.userId(), settings);
        return settings;
    }

    @Override
    public void deleteByUserId(UUID userId) {
        stored.remove(userId);
    }
}
