package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

interface IntegrationProviderJpaRepository extends JpaRepository<IntegrationProviderEntity, String> {

    List<IntegrationProviderEntity> findAllByOrderBySortOrderAsc();
}
