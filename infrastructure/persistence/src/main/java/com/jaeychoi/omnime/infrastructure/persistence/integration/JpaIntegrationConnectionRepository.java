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
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 암호화·복호화는 저장소 경계에서만 일어난다. 도메인은 평문 토큰만 본다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaIntegrationConnectionRepository implements IntegrationConnectionRepository {

    private final IntegrationConnectionJpaRepository connections;
    private final SecretCipher cipher;

    @Override
    public List<IntegrationConnection> findAllByUserId(UUID userId) {
        return connections.findByUserIdOrderByConnectedAtAsc(userId).stream()
                .map(entity -> entity.toDomain(cipher))
                .toList();
    }

    @Override
    public Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId) {
        return connections.findByIdAndUserId(id, userId).map(entity -> entity.toDomain(cipher));
    }

    @Override
    public Optional<IntegrationConnection> findById(UUID id) {
        return connections.findById(id).map(entity -> entity.toDomain(cipher));
    }

    @Override
    public Optional<IntegrationConnection> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId) {
        return connections
                .findByUserIdAndProviderKeyAndExternalAccountId(userId, providerKey, externalAccountId)
                .map(entity -> entity.toDomain(cipher));
    }

    @Override
    public List<IntegrationConnection> findAllByProviderKeyAndExternalAccountId(
            String providerKey, String externalAccountId) {
        return connections
                .findByProviderKeyAndExternalAccountIdOrderByConnectedAtAsc(providerKey, externalAccountId)
                .stream()
                .map(entity -> entity.toDomain(cipher))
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
                .map(entity -> entity.toDomain(cipher))
                .toList();
    }

    @Override
    public boolean claimForRefresh(UUID id, Instant claimedUntil, Instant now) {
        return connections.claimForRefresh(id, claimedUntil.atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC))
                == 1;
    }

    @Override
    public IntegrationConnection save(IntegrationConnection connection) {
        return connections
                .saveAndFlush(IntegrationConnectionEntity.from(connection, cipher))
                .toDomain(cipher);
    }

    @Override
    public void deleteById(UUID id) {
        connections.deleteById(id);
    }
}
