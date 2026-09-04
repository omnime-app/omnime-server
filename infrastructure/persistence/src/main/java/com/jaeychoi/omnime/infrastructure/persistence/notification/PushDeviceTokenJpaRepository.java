package com.jaeychoi.omnime.infrastructure.persistence.notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.jaeychoi.omnime.domain.notification.PushProvider;

interface PushDeviceTokenJpaRepository extends JpaRepository<PushDeviceTokenEntity, UUID> {

    List<PushDeviceTokenEntity> findAllByUserIdAndProviderOrderByLastSeenAtDesc(UUID userId, PushProvider provider);

    Optional<PushDeviceTokenEntity> findByProviderAndToken(PushProvider provider, String token);

    /**
     * 충돌하면 소유자까지 갱신한다. 같은 기기에 다른 계정이 로그인하면 그 기기의 수신 주소는 이제 새
     * 계정의 것이고, 앞 계정 앞으로 가던 발송은 그 자리에서 끊겨야 한다.
     *
     * <p>{@code id}는 새 행일 때만 쓰인다. 충돌한 행의 id를 바꾸면 이미 그 id를 들고 있는 쪽이 가리킬
     * 대상을 잃는다. {@code created_at}도 그대로 둔다 — 처음 등록한 시각이지 마지막 등록 시각이
     * 아니다. 마지막은 {@code last_seen_at}이 갖는다.
     *
     * <p>enum을 문자열로 받는 이유는 네이티브 질의라 Hibernate의 enum 변환을 거치지 않기 때문이다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO push_device_tokens (
                        id, user_id, token, platform, provider, environment, created_at, updated_at, last_seen_at)
                    VALUES (
                        CAST(:id AS uuid), CAST(:userId AS uuid), :token, :platform, :provider, :environment,
                        CAST(:now AS timestamptz), CAST(:now AS timestamptz), CAST(:now AS timestamptz))
                    ON CONFLICT (provider, token) DO UPDATE SET
                        user_id = EXCLUDED.user_id,
                        platform = EXCLUDED.platform,
                        environment = EXCLUDED.environment,
                        last_seen_at = EXCLUDED.last_seen_at,
                        updated_at = NOW()
                    """,
            nativeQuery = true)
    void upsert(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("token") String token,
            @Param("platform") String platform,
            @Param("provider") String provider,
            @Param("environment") String environment,
            @Param("now") Instant now);

    /** {@code user_id} 조건이 남의 토큰을 걸러 낸다. 로그아웃은 자기 기기만 놓는다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            delete from PushDeviceTokenEntity device
            where device.userId = :userId and device.provider = :provider and device.token = :token
            """)
    void deleteByUserIdAndProviderAndToken(
            @Param("userId") UUID userId, @Param("provider") PushProvider provider, @Param("token") String token);

    /** 제공자가 죽었다고 답한 토큰. 누구 것인지 묻지 않는다 — 그 판정은 사용자가 아니라 토큰에 대한 것이다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PushDeviceTokenEntity device where device.provider = :provider and device.token = :token")
    void deleteByProviderAndToken(@Param("provider") PushProvider provider, @Param("token") String token);

    /** 탈퇴 정리. 제공자를 묻지 않는다 —— 하나라도 남으면 그 하나로 발송이 나간다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PushDeviceTokenEntity device where device.userId = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);
}
