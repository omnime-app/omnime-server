package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;

interface IntegrationProviderJpaRepository extends JpaRepository<IntegrationProviderEntity, String> {

    List<IntegrationProviderEntity> findAllByKindOrderBySortOrderAsc(IntegrationProviderKind kind);
}
