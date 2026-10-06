package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 암호화·복호화는 저장소 경계에서만 일어난다. 도메인은 평문 토큰만 본다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaIntegrationConnectionRepository implements IntegrationConnectionRepository {

    private final IntegrationConnectionJpaRepository connections;

    @Override
    public List<IntegrationConnection> findAllByUserId(UUID userId) {
        return connections.findByUserIdOrderByConnectedAtAsc(userId).stream()
                .map(entity -> entity.toDomain())
                .toList();
    }

    @Override
    public int countLiveByUserId(UUID userId) {
        return connections.countByUserIdAndDisconnectRequestedAtIsNull(userId);
    }

    @Override
    public List<IntegrationConnection> findLiveByTeamId(UUID teamId) {
        return connections.findByTeamIdAndDisconnectRequestedAtIsNullOrderByConnectedAtAsc(teamId).stream()
                .map(entity -> entity.toDomain())
                .toList();
    }

    @Override
    public Optional<IntegrationConnection> findLiveByIdAndTeamId(UUID id, UUID teamId) {
        return connections
                .findByIdAndTeamIdAndDisconnectRequestedAtIsNull(id, teamId)
                .map(entity -> entity.toDomain());
    }

    @Override
    public Optional<IntegrationConnection> findById(UUID id) {
        return connections.findById(id).map(entity -> entity.toDomain());
    }

    @Override
    public Optional<IntegrationConnection> findLiveByTeamIdAndProviderKeyAndExternalAccountId(
            UUID teamId, String providerKey, String externalAccountId) {
        return connections
                .findByTeamIdAndProviderKeyAndExternalAccountIdAndDisconnectRequestedAtIsNull(
                        teamId, providerKey, externalAccountId)
                .map(entity -> entity.toDomain());
    }

    @Override
    public List<UUID> requestDisconnectByTeamId(UUID teamId, IntegrationDisconnectReason reason, Instant at) {
        return connections.requestDisconnectByTeamId(teamId, reason.name(), at.atOffset(ZoneOffset.UTC));
    }

    @Override
    public List<IntegrationConnection> findDisconnectRequested(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return connections.findByDisconnectRequestedAtIsNotNullOrderByDisconnectRequestedAtAsc(Limit.of(limit)).stream()
                .map(entity -> entity.toDomain())
                .toList();
    }

    @Override
    public List<IntegrationConnection> findAllSelectingRoom(String providerKey, String externalRoomId) {
        return connections.findAllSelectingRoom(providerKey, externalRoomId).stream()
                .map(entity -> entity.toDomain())
                .toList();
    }

    @Override
    public List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit) {
        // 배치를 끄려고 0을 넣는 일이 실제로 있다. Limit.of(0)은 예외라서 회차마다 죽는다.
        if (limit <= 0) {
            return List.of();
        }
        return connections
                .findByStatusAndAccessTokenExpiresAtLessThanEqualOrderByAccessTokenExpiresAtAsc(
                        IntegrationConnectionStatus.CONNECTED, threshold.atOffset(ZoneOffset.UTC), Limit.of(limit))
                .stream()
                .map(entity -> entity.toDomain())
                .toList();
    }

    @Override
    public IntegrationConnection save(IntegrationConnection connection) {
        return connections
                .saveAndFlush(IntegrationConnectionEntity.from(connection))
                .toDomain();
    }

    @Override
    public void deleteById(UUID id) {
        connections.deleteById(id);
    }
}
