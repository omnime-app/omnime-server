package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

/** presigned URL 발급 로직 자체는 {@code infrastructure:storage}가 검증한다. 여기서는 호출만 흉내낸다. */
final class StubAssetStorage implements AssetStorage {

    @Override
    public PresignedUpload presignedUpload(
            String objectKey, String mimeType, long maxSizeBytes, Duration ttl, AssetVisibility visibility) {
        return new PresignedUpload(
                URI.create("https://bucket.example.com/" + objectKey),
                Instant.now().plus(ttl));
    }

    @Override
    public URI readUrl(String objectKey, AssetVisibility visibility) {
        return URI.create("https://bucket.example.com/" + objectKey);
    }
}
