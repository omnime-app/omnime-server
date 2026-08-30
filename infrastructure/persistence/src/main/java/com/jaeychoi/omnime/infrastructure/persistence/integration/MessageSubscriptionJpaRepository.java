package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface MessageSubscriptionJpaRepository extends JpaRepository<MessageSubscriptionEntity, UUID> {

    List<MessageSubscriptionEntity> findByConnectionIdOrderByExternalSubscriptionIdAsc(UUID connectionId);

    Optional<MessageSubscriptionEntity> findByExternalSubscriptionId(String externalSubscriptionId);
}
