package com.jaeychoi.omnime.infrastructure.redis;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.asset.AssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.PresignedRead;

/**
 * 발급한 읽기 주소를 객체 키마다 붙잡아 둔다. 키는 {@code asset-read-url:<objectKey>}이고 값은
 * {@code <만료 epoch초>|<주소>}다.
 *
 * <p><b>캐시 수명은 주소의 남은 수명에서 여유분을 뺀 값이다.</b> 따로 받지 않고 빼서 구하는 이유는
 * 둘을 거꾸로 적을 수 없게 하기 위해서다 — 캐시가 주소보다 오래 살면 캐시 창의 끝에서 거의 죽은
 * 주소를 나눠 주게 되고, 그건 캐시가 없는 것보다 나쁘다. 여유분이 3시간이고 주소가 24시간이면 캐시는
 * 21시간이며, 창의 맨 끝에 받아 간 주소도 최소 3시간은 살아 있다.
 *
 * <p>객체 키는 {@code {userId}/{assetId}.{ext}}라 사용자별로 이미 갈라져 있다. 한 사용자의 주소가
 * 다른 사용자에게 나갈 수 있는 키 충돌이 없다.
 *
 * <p><b>읽기 주소만 담는다.</b> 업로드 presign은 1회용이고 크기·MIME까지 서명에 묶여 있어 재사용하면
 * 안 된다.
 */
final class RedisAssetReadUrlCache implements AssetReadUrlCache {

    private static final String PREFIX = "asset-read-url:";
    private static final char SEPARATOR = '|';

    private final StringRedisTemplate redis;
    private final Duration margin;
    private final Clock clock;

    RedisAssetReadUrlCache(StringRedisTemplate redis, Duration margin, Clock clock) {
        this.redis = redis;
        this.margin = margin;
        this.clock = clock;
    }

    @Override
    public Optional<PresignedRead> find(String objectKey) {
        return Optional.ofNullable(redis.opsForValue().get(key(objectKey))).flatMap(RedisAssetReadUrlCache::parse);
    }

    /** {@code MGET} 한 번. 사람 목록의 사진이 여럿이어도 Redis에는 한 번 다녀온다. */
    @Override
    public Map<String, PresignedRead> findAll(Collection<String> objectKeys) {
        Map<String, PresignedRead> found = new LinkedHashMap<>();
        if (objectKeys.isEmpty()) {
            return found;
        }
        List<String> keys = List.copyOf(objectKeys);
        List<String> stored = redis.opsForValue()
                .multiGet(keys.stream().map(RedisAssetReadUrlCache::key).toList());
        if (stored == null) {
            return found;
        }
        for (int i = 0; i < keys.size(); i++) {
            String value = stored.get(i);
            if (value != null) {
                String objectKey = keys.get(i);
                parse(value).ifPresent(read -> found.put(objectKey, read));
            }
        }
        return found;
    }

    /**
     * {@code SETNX}는 원자적이다. 같은 객체를 동시에 두 요청이 물어 각자 서명하더라도, 저장되는 것도
     * 두 요청이 받아 가는 것도 하나뿐이라 주소가 갈리지 않는다.
     *
     * <p>기존 값이 있으면 <b>수명을 늘리지 않는다.</b> 조회마다 TTL을 밀면 자주 보는 사진의 주소가
     * 영원히 갱신되지 않고, 언젠가 만료된 주소를 캐시가 계속 내주게 된다.
     */
    @Override
    public PresignedRead putIfAbsent(String objectKey, PresignedRead read) {
        Duration ttl = cacheTtlFor(read);
        if (ttl == null) {
            return read;
        }
        String key = key(objectKey);
        if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, encode(read), ttl))) {
            return read;
        }
        return find(objectKey).orElse(read);
    }

    /** 남은 수명이 여유분보다 짧은 주소는 담지 않는다. 담아 봐야 곧 죽을 주소를 나눠 주게 된다. */
    private Duration cacheTtlFor(PresignedRead read) {
        if (read.expiresAt() == null) {
            // 만료가 없는 공개 자산. 주소가 늘 같으므로 캐시할 것이 없다.
            return null;
        }
        Duration ttl = Duration.between(clock.instant(), read.expiresAt()).minus(margin);
        return ttl.isPositive() ? ttl : null;
    }

    private static String encode(PresignedRead read) {
        return read.expiresAt().getEpochSecond() + String.valueOf(SEPARATOR) + read.url();
    }

    /** 형식이 깨진 값은 예외가 아니라 캐시 미스로 다룬다. 새로 서명하면 되는 일이다. */
    private static Optional<PresignedRead> parse(String stored) {
        int separator = stored.indexOf(SEPARATOR);
        if (separator < 0) {
            return Optional.empty();
        }
        try {
            Instant expiresAt = Instant.ofEpochSecond(Long.parseLong(stored.substring(0, separator)));
            return Optional.of(new PresignedRead(URI.create(stored.substring(separator + 1)), expiresAt));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String key(String objectKey) {
        return PREFIX + objectKey;
    }
}
