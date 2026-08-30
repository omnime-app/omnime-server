package com.jaeychoi.omnime.domain.user.automation;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@link GetAutomationSettingsTest}와 {@link UpdateAutomationSettingsTest}가 함께 쓰는 인메모리 더블. */
final class InMemoryAutomationSettings implements AutomationSettingsRepository {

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
}
