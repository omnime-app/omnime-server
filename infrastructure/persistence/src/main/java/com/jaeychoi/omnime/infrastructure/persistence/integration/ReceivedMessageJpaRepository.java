package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReceivedMessageJpaRepository extends JpaRepository<ReceivedMessageEntity, UUID> {

    /** 아직 잠기지 않은 메시지. 본문은 NOT NULL이라 조건이 하나면 된다. */
    List<ReceivedMessageEntity> findByBodyEncIsNull(Limit limit);

    long countByBodyEncIsNull();

    boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId);
}
