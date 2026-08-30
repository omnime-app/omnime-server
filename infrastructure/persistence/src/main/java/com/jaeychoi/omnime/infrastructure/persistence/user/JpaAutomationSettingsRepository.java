package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaAutomationSettingsRepository implements AutomationSettingsRepository {

    private final AutomationSettingsJpaRepository automationSettings;
    private final AutomationSourceOverrideJpaRepository sourceOverrides;
    private final TransactionTemplate transactionTemplate;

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
                            entry.getKey().value(),
                            entry.getValue().name()))
                    .toList();
            sourceOverrides.saveAll(newOverrides);
            return toDomain(saved, newOverrides);
        });
    }

    /**
     * 저장된 출처 키는 V38 이후 소문자다. 그 앞에 대문자로 들어간 행이 남아 있어도
     * {@link InputSourceKey}가 정규화하므로 같은 키로 읽힌다.
     */
    private AutomationSettings toDomain(
            AutomationSettingsEntity entity, List<AutomationSourceOverrideEntity> overrideEntities) {
        Map<InputSourceKey, AutomationMode> overridesByKey = overrideEntities.stream()
                .collect(Collectors.toMap(
                        override -> InputSourceKey.of(override.sourceKind()),
                        override -> AutomationMode.valueOf(override.mode())));
        return new AutomationSettings(
                entity.userId(),
                AutomationMode.valueOf(entity.defaultMode()),
                overridesByKey,
                entity.minimumConfidence());
    }
}
