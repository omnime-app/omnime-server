package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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

    /**
     * 갱신을 집는다. 바뀐 행 수가 곧 판정이다 — 조건이 UPDATE 안에 있어야 동시에 들어온 둘 중 하나만
     * 통과한다.
     *
     * <p>네이티브 질의이고 엔티티에 이 컬럼이 없다. 매핑해 두면 도메인 레코드로 엔티티를 새로 만드는
     * {@code save}가 이 값을 조용히 NULL로 되돌린다.
     */
    @Modifying
    @Transactional
    @Query(
            value =
                    """
                    UPDATE integration_connections
                    SET refresh_claimed_until = :claimedUntil
                    WHERE id = :id
                      AND (refresh_claimed_until IS NULL OR refresh_claimed_until <= :now)
                    """,
            nativeQuery = true)
    int claimForRefresh(
            @Param("id") UUID id, @Param("claimedUntil") OffsetDateTime claimedUntil, @Param("now") OffsetDateTime now);
}
