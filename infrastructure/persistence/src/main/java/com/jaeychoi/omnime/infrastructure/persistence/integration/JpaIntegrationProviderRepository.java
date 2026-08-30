package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaIntegrationProviderRepository implements IntegrationProviderRepository {

    private final IntegrationProviderJpaRepository providers;

    @Override
    public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
        return providers.findAllByKindOrderBySortOrderAsc(kind).stream()
                .map(IntegrationProviderEntity::toDomain)
                .toList();
    }

    @Override
    public Optional<IntegrationProvider> findByKey(String key) {
        return providers.findById(key).map(IntegrationProviderEntity::toDomain);
    }
}
