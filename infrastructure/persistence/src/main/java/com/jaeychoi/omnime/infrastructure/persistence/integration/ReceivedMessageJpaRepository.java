package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface ReceivedMessageJpaRepository extends JpaRepository<ReceivedMessageEntity, UUID> {

    boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId);
}
