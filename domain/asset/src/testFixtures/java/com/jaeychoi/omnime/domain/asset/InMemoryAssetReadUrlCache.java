package com.jaeychoi.omnime.domain.asset;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 캐시가 <b>있다</b>는 것만 흉내낸다. 만료 시각 계산과 원자성은 Redis 어댑터가 지키는 것이고
 * {@code RedisAssetReadUrlCacheTest}가 고정한다. 여기서는 {@link #expireEverything()}으로 창이 닫힌
 * 상황을 만든다.
 */
public final class InMemoryAssetReadUrlCache implements AssetReadUrlCache {

    private final Map<String, PresignedRead> stored = new HashMap<>();

    @Override
    public Optional<PresignedRead> find(String objectKey) {
        return Optional.ofNullable(stored.get(objectKey));
    }

    @Override
    public PresignedRead putIfAbsent(String objectKey, PresignedRead read) {
        return stored.putIfAbsent(objectKey, read) == null ? read : stored.get(objectKey);
    }

    void expireEverything() {
        stored.clear();
    }
}
