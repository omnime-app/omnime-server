package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** presigned URL 발급 로직 자체는 {@code infrastructure:storage}가 검증한다. 여기서는 호출만 흉내낸다. */
public final class StubAssetStorage implements AssetStorage {

    static final Duration READ_TTL = Duration.ofHours(24);

    /** 공개 버킷의 주소 베이스. 공개 자산은 서명 없이 여기에 객체 키를 붙인 주소다. */
    public static final String PUBLIC_BASE_URL = "https://public.example.com";

    /** 서명은 부를 때마다 달라진다. 캐시가 실제로 재사용되는지를 이 값으로 가려낸다. */
    private final AtomicInteger signatures = new AtomicInteger();

    private final List<String> deletedObjectKeys = new CopyOnWriteArrayList<>();

    private final Map<String, AssetVisibility> deletedFrom = new ConcurrentHashMap<>();

    @Override
    public PresignedUpload presignedUpload(
            String objectKey, String mimeType, long maxSizeBytes, Duration ttl, AssetVisibility visibility) {
        return new PresignedUpload(
                URI.create("https://bucket.example.com/" + objectKey),
                Instant.now().plus(ttl));
    }

    @Override
    public PresignedRead presignedRead(String objectKey, AssetVisibility visibility) {
        if (visibility == AssetVisibility.PUBLIC) {
            return new PresignedRead(URI.create(PUBLIC_BASE_URL + "/" + objectKey), null);
        }
        return new PresignedRead(
                URI.create("https://bucket.example.com/" + objectKey + "?sig=" + signatures.incrementAndGet()),
                Instant.now().plus(READ_TTL));
    }

    @Override
    public void delete(String objectKey, AssetVisibility visibility) {
        deletedObjectKeys.add(objectKey);
        deletedFrom.put(objectKey, visibility);
    }

    /** 서명한 횟수. 목록이 캐시를 거치는지를 다른 모듈의 시험도 본다. */
    public int signatureCount() {
        return signatures.get();
    }

    /** 그 객체를 어느 버킷에서 지웠는지. 지운 적이 없으면 {@code null}. */
    public AssetVisibility deletedFrom(String objectKey) {
        return deletedFrom.get(objectKey);
    }

    /** 지운 객체 키, 지운 차례. */
    public List<String> deletedObjectKeys() {
        return List.copyOf(deletedObjectKeys);
    }
}
