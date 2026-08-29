package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.AutomationMode;
import com.jaeychoi.omnime.domain.user.AutomationSettings;
import com.jaeychoi.omnime.domain.user.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.InputSourceKind;

final class JpaAutomationSettingsRepository implements AutomationSettingsRepository {

    private final AutomationSettingsJpaRepository automationSettings;
    private final AutomationSourceOverrideJpaRepository sourceOverrides;
    private final TransactionTemplate transactionTemplate;

    JpaAutomationSettingsRepository(
            AutomationSettingsJpaRepository automationSettings,
            AutomationSourceOverrideJpaRepository sourceOverrides,
            TransactionTemplate transactionTemplate) {
        this.automationSettings = automationSettings;
        this.sourceOverrides = sourceOverrides;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public Optional<AutomationSettings> findByUserId(UUID userId) {
        return automationSettings
                .findById(userId)
                .map(entity -> toDomain(entity, sourceOverrides.findByUserId(userId)));
    }

    @Override
    public AutomationSettings save(AutomationSettings settings) {
        // 기본 설정과 소스별 재정의는 함께 저장돼야 한다. 재정의만 반영되고 기본 설정이 실패한(또는
        // 그 반대) 상태를 만들지 않는다. 재정의는 통째로 지우고 준 것만 다시 넣는다.
        return transactionTemplate.execute(status -> {
            AutomationSettingsEntity saved = automationSettings.saveAndFlush(new AutomationSettingsEntity(
                    settings.userId(), settings.defaultMode().name(), settings.minimumConfidence()));
            sourceOverrides.deleteByUserId(saved.userId());
            List<AutomationSourceOverrideEntity> newOverrides = settings.sourceOverrides().entrySet().stream()
                    .map(entry -> new AutomationSourceOverrideEntity(
                            saved.userId(),
                            entry.getKey().name(),
                            entry.getValue().name()))
                    .toList();
            sourceOverrides.saveAll(newOverrides);
            return toDomain(saved, newOverrides);
        });
    }

    private AutomationSettings toDomain(
            AutomationSettingsEntity entity, List<AutomationSourceOverrideEntity> overrideEntities) {
        Map<InputSourceKind, AutomationMode> overridesByKind = overrideEntities.stream()
                .collect(Collectors.toMap(
                        override -> InputSourceKind.valueOf(override.sourceKind()),
                        override -> AutomationMode.valueOf(override.mode())));
        return new AutomationSettings(
                entity.userId(),
                AutomationMode.valueOf(entity.defaultMode()),
                overridesByKind,
                entity.minimumConfidence());
    }
}
