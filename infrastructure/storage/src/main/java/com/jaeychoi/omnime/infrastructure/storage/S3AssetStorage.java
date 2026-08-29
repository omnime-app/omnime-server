package com.jaeychoi.omnime.infrastructure.storage;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/**
 * {@code S3Presigner}로 서명만 계산한다 — 발급 시점에 S3로 네트워크 호출을 하지 않는다.
 *
 * <p>{@code contentLength}를 {@code PutObjectRequest}에 실어 서명에 포함시킨다. 클라이언트가 다른
 * 크기의 본문으로 PUT하면 서명이 맞지 않아 S3가 요청을 거부한다 — presigned 조건으로 최대 크기를
 * 강제하는 실질적인 수단이다.
 */
final class S3AssetStorage implements AssetStorage {

    private final S3Presigner presigner;
    private final StorageProperties properties;

    S3AssetStorage(S3Presigner presigner, StorageProperties properties) {
        this.presigner = presigner;
        this.properties = properties;
    }

    @Override
    public PresignedUpload presignedUpload(String objectKey, String mimeType, long maxSizeBytes, Duration ttl) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .contentType(mimeType)
                .contentLength(maxSizeBytes)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presigned = presigner.presignPutObject(presignRequest);
        return new PresignedUpload(toUri(presigned), presigned.expiration());
    }

    @Override
    public URI publicUrl(String objectKey) {
        return URI.create(
                "https://%s.s3.%s.amazonaws.com/%s".formatted(properties.bucket(), properties.region(), objectKey));
    }

    private static URI toUri(PresignedPutObjectRequest presigned) {
        try {
            return presigned.url().toURI();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("S3 returned a malformed presigned URL", e);
        }
    }
}
