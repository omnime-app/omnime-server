package com.jaeychoi.omnime.infrastructure.persistence.notification;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.notification.DevicePlatform;
import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
import com.jaeychoi.omnime.domain.notification.PushProvider;

/**
 * 읽기 전용 매핑이다. 저장은 {@code (provider, token)} 유니크 키로 충돌을 판정해야 해서 JPA가 아니라
 * 네이티브 upsert가 한다({@link PushDeviceTokenJpaRepository#upsert}).
 *
 * <p>{@code updatedAt}은 매핑하지 않는다. DB가 채우는 감사 값이고 도메인이 쓰지 않는다.
 */
@Entity
@Table(name = "push_device_tokens")
class PushDeviceTokenEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DevicePlatform platform;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PushProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PushEnvironment environment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    protected PushDeviceTokenEntity() {}

    DeviceToken toDomain() {
        return new DeviceToken(id, userId, token, platform, provider, environment, createdAt, lastSeenAt);
    }
}
