package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Duration;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotStore;

import lombok.extern.slf4j.Slf4j;

/**
 * 마지막 스냅샷 — 작은 JSON 하나를 키 하나에 {@code SET PX}로 두고 {@code GET}으로 읽는다. 개수와 시각만 들어 있어 잠그지 않는다. 수명(60초)이
 * 지나면 사라지므로 수집기가 멈췄다는 것이 "값 없음"으로 드러난다.
 */
@Slf4j
final class RedisOpsSnapshotStore implements OpsSnapshotStore {

    static final String KEY = "omnime:ops:snapshot";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    RedisOpsSnapshotStore(StringRedisTemplate redis, ObjectMapper objectMapper, Duration ttl) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.ttl = ttl;
    }

    @Override
    public void putLatest(OpsSnapshot snapshot) {
        try {
            redis.opsForValue().set(KEY, objectMapper.writeValueAsString(snapshot), ttl);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("ops snapshot could not be serialized", failure);
        }
    }

    @Override
    public Optional<OpsSnapshot> latest() {
        String json = redis.opsForValue().get(KEY);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, OpsSnapshot.class));
        } catch (JsonProcessingException failure) {
            // 모양이 바뀐 배포 직후의 옛 값이다. 다음 회차(기본 30초)가 새로 쓴다.
            log.warn("ops snapshot in redis could not be read: {}", failure.getOriginalMessage());
            return Optional.empty();
        }
    }
}
