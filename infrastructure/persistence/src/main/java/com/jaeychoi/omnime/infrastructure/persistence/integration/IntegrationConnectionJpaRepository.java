package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;

interface IntegrationConnectionJpaRepository extends JpaRepository<IntegrationConnectionEntity, UUID> {

    List<IntegrationConnectionEntity> findByUserIdOrderByConnectedAtAsc(UUID userId);

    Optional<IntegrationConnectionEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<IntegrationConnectionEntity> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId);

    /**
     * 방을 고른 연동. {@code integration_rooms}의 유니크는 {@code connection_id}가 앞이라 방 id로 찾는 데
     * 쓰이지 못한다 — {@code external_room_id} 인덱스가 따로 있다. 메시지가 들어올 때마다 도는 질의다.
     */
    @Query(
            """
            SELECT c FROM IntegrationConnectionEntity c
            WHERE c.providerKey = :providerKey
              AND EXISTS (
                SELECT r.id FROM IntegrationRoomEntity r
                WHERE r.connectionId = c.id AND r.externalRoomId = :externalRoomId)
            ORDER BY c.connectedAt ASC
            """)
    List<IntegrationConnectionEntity> findAllSelectingRoom(
            @Param("providerKey") String providerKey, @Param("externalRoomId") String externalRoomId);

    /**
     * 만료가 없는 토큰은 이름에 드러나지 않지만 함께 빠진다 — SQL에서 {@code NULL <= ?}는 참이 아니다.
     * 조건을 따로 쓰지 않아도 되는 대신, 그 사실이 포트 문서와 인메모리 대역에 적혀 있어야 한다.
     */
    List<IntegrationConnectionEntity> findByStatusAndAccessTokenExpiresAtLessThanEqualOrderByAccessTokenExpiresAtAsc(
            IntegrationConnectionStatus status, OffsetDateTime threshold, Limit limit);
}
