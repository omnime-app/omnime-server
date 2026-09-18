package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface IntegrationRoomJpaRepository extends JpaRepository<IntegrationRoomEntity, UUID> {

    List<IntegrationRoomEntity> findByConnectionIdOrderByNameAsc(UUID connectionId);

    void deleteByConnectionId(UUID connectionId);

    /**
     * 부모 연동 행을 잠근다. 같은 연동의 선택 교체끼리만 줄을 세우려는 것이라 {@code FOR UPDATE}가 아니라
     * {@code FOR NO KEY UPDATE}다 — 앞의 것은 이 연동을 외래 키로 가리키는 다른 테이블의 삽입(수신
     * 메시지 등)까지 막는다.
     */
    @Query(
            value = "SELECT id FROM integration_connections WHERE id = :connectionId FOR NO KEY UPDATE",
            nativeQuery = true)
    List<UUID> lockConnection(@Param("connectionId") UUID connectionId);
}
