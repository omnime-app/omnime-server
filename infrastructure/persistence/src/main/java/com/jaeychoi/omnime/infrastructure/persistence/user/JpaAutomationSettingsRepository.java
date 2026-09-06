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
    private final AutomationConnectionOverrideJpaRepository connectionOverrides;
    private final TransactionTemplate transactionTemplate;

    @Override
    public Optional<AutomationSettings> findByUserId(UUID userId) {
        return automationSettings
                .findById(userId)
                .map(entity -> toDomain(
                        entity, sourceOverrides.findByUserId(userId), connectionOverrides.findByUserId(userId)));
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
            // 연동별 재정의도 같은 트랜잭션에서 통째로 갈아 끼운다. 출처 재정의만 반영되고 이쪽이
            // 실패한 상태를 만들지 않는다.
            connectionOverrides.deleteByUserId(saved.userId());
            List<AutomationConnectionOverrideEntity> newConnectionOverrides =
                    settings.connectionOverrides().entrySet().stream()
                            .map(entry -> new AutomationConnectionOverrideEntity(
                                    saved.userId(),
                                    entry.getKey(),
                                    entry.getValue().name()))
                            .toList();
            connectionOverrides.saveAll(newConnectionOverrides);
            return toDomain(saved, newOverrides, newConnectionOverrides);
        });
    }

    /** 재정의만 남으면 다음 조회가 기본값 위에 남의 시절 재정의를 얹어 읽는다. 둘을 함께 지운다. */
    @Override
    public void deleteByUserId(UUID userId) {
        transactionTemplate.executeWithoutResult(status -> {
            sourceOverrides.deleteByUserId(userId);
            connectionOverrides.deleteByUserId(userId);
            automationSettings.deleteByUserId(userId);
        });
    }

    /**
     * 저장된 출처 키는 V38 이후 소문자다. 그 앞에 대문자로 들어간 행이 남아 있어도
     * {@link InputSourceKey}가 정규화하므로 같은 키로 읽힌다.
     */
    private AutomationSettings toDomain(
            AutomationSettingsEntity entity,
            List<AutomationSourceOverrideEntity> overrideEntities,
            List<AutomationConnectionOverrideEntity> connectionOverrideEntities) {
        Map<InputSourceKey, AutomationMode> overridesByKey = overrideEntities.stream()
                .collect(Collectors.toMap(
                        override -> InputSourceKey.of(override.sourceKind()),
                        override -> AutomationMode.valueOf(override.mode()),
                        // 정규화하면 같은 키가 되는 두 행이 남아 있을 수 있다. PK는 정규화 전 값이라
                        // 그것을 막지 못한다. 병합 함수가 없으면 그 사용자는 설정 화면도 자동화 판정도
                        // 통째로 못 쓴다 — 어느 쪽을 남기든 죽는 것보다 낫다.
                        (kept, duplicate) -> kept));
        Map<UUID, AutomationMode> overridesByConnection = connectionOverrideEntities.stream()
                .collect(Collectors.toMap(
                        AutomationConnectionOverrideEntity::connectionId,
                        override -> AutomationMode.valueOf(override.mode()),
                        (kept, duplicate) -> kept));
        return new AutomationSettings(
                entity.userId(),
                AutomationMode.valueOf(entity.defaultMode()),
                overridesByKey,
                overridesByConnection,
                entity.minimumConfidence());
    }
}
