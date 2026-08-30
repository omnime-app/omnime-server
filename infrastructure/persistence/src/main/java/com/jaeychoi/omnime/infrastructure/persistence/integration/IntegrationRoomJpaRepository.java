package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface IntegrationRoomJpaRepository extends JpaRepository<IntegrationRoomEntity, UUID> {

    List<IntegrationRoomEntity> findByConnectionIdOrderByNameAsc(UUID connectionId);

    void deleteByConnectionId(UUID connectionId);
}
