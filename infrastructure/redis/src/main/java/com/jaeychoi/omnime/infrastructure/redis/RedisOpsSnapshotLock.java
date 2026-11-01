package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotLock;

/** 수집 회차 잠금. {@code SET NX PX}로 잡고 풀지 않는다 — 까닭은 {@link OpsSnapshotLock}. */
final class RedisOpsSnapshotLock implements OpsSnapshotLock {

    static final String KEY = "ops-snapshot";

    private final StringRedisTemplate redis;

    RedisOpsSnapshotLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<String> tryAcquire(Duration ttl) {
        String token = UUID.randomUUID().toString();
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(KEY, token, ttl))
                ? Optional.of(token)
                : Optional.empty();
    }
}
