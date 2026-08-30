package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface IntegrationConnectionJpaRepository extends JpaRepository<IntegrationConnectionEntity, UUID> {

    List<IntegrationConnectionEntity> findByUserIdOrderByConnectedAtAsc(UUID userId);

    Optional<IntegrationConnectionEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<IntegrationConnectionEntity> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId);

    List<IntegrationConnectionEntity> findByProviderKeyAndExternalAccountIdOrderByConnectedAtAsc(
            String providerKey, String externalAccountId);
}
