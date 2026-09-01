package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;

interface IntegrationConnectionJpaRepository extends JpaRepository<IntegrationConnectionEntity, UUID> {

    List<IntegrationConnectionEntity> findByUserIdOrderByConnectedAtAsc(UUID userId);

    Optional<IntegrationConnectionEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<IntegrationConnectionEntity> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId);

    List<IntegrationConnectionEntity> findByProviderKeyAndExternalAccountIdOrderByConnectedAtAsc(
            String providerKey, String externalAccountId);

    /**
     * 만료가 없는 토큰은 이름에 드러나지 않지만 함께 빠진다 — SQL에서 {@code NULL <= ?}는 참이 아니다.
     * 조건을 따로 쓰지 않아도 되는 대신, 그 사실이 포트 문서와 인메모리 대역에 적혀 있어야 한다.
     */
    List<IntegrationConnectionEntity> findByStatusAndAccessTokenExpiresAtLessThanEqualOrderByAccessTokenExpiresAtAsc(
            IntegrationConnectionStatus status, OffsetDateTime threshold, Limit limit);
}
