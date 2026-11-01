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
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;

interface IntegrationConnectionJpaRepository extends JpaRepository<IntegrationConnectionEntity, UUID> {

    List<IntegrationConnectionEntity> findByUserIdOrderByConnectedAtAsc(UUID userId);

    int countByUserIdAndDisconnectRequestedAtIsNull(UUID userId);

    List<IntegrationConnectionEntity> findByTeamIdAndDisconnectRequestedAtIsNullOrderByConnectedAtAsc(UUID teamId);

    Optional<IntegrationConnectionEntity> findByIdAndTeamIdAndDisconnectRequestedAtIsNull(UUID id, UUID teamId);

    Optional<IntegrationConnectionEntity> findByTeamIdAndProviderKeyAndExternalAccountIdAndDisconnectRequestedAtIsNull(
            UUID teamId, String providerKey, String externalAccountId);

    /** 해제 요청을 적고 적은 줄의 id를 돌려준다. 모임 잠금 안에서 부른다. */
    @Query(
            value =
                    """
                    UPDATE integration_connections
                       SET disconnect_requested_at = :at, disconnect_reason = :reason, updated_at = :at
                     WHERE team_id = :teamId AND disconnect_requested_at IS NULL
                    RETURNING id
                    """,
            nativeQuery = true)
    List<UUID> requestDisconnectByTeamId(
            @Param("teamId") UUID teamId, @Param("reason") String reason, @Param("at") OffsetDateTime at);

    List<IntegrationConnectionEntity> findByDisconnectRequestedAtIsNotNullOrderByDisconnectRequestedAtAsc(Limit limit);

    /**
     * 방을 고른 <b>받는</b> 연동 — 해제를 기다리지 않고 붙은 모임이 진행 중인 것. {@code integration_rooms}의 유니크는
     * {@code connection_id}가 앞이라 방 id로 찾는 데 쓰이지 못한다 — {@code external_room_id} 인덱스가 따로 있다. 메시지가 들어올
     * 때마다 도는 질의다. 모임 상태는 teams와 조인해 본다(멈춤을 따로 적지 않는다).
     */
    @Query(
            value =
                    """
                    SELECT c.* FROM integration_connections c
                      JOIN teams t ON t.id = c.team_id AND t.status = 'ACTIVE' AND """
                            + VisibleTeams.VISIBLE_T
                            + """
                     WHERE c.provider_key = :providerKey
                       AND c.disconnect_requested_at IS NULL
                       AND EXISTS (
                         SELECT 1 FROM integration_rooms r
                          WHERE r.connection_id = c.id AND r.external_room_id = :externalRoomId)
                     ORDER BY c.connected_at ASC
                    """,
            nativeQuery = true)
    List<IntegrationConnectionEntity> findAllSelectingRoom(
            @Param("providerKey") String providerKey, @Param("externalRoomId") String externalRoomId);

    /**
     * 만료가 없는 토큰은 이름에 드러나지 않지만 함께 빠진다 — SQL에서 {@code NULL <= ?}는 참이 아니다.
     * 조건을 따로 쓰지 않아도 되는 대신, 그 사실이 포트 문서와 인메모리 대역에 적혀 있어야 한다.
     */
    List<IntegrationConnectionEntity> findByStatusAndAccessTokenExpiresAtLessThanEqualOrderByAccessTokenExpiresAtAsc(
            IntegrationConnectionStatus status, OffsetDateTime threshold, Limit limit);
}
