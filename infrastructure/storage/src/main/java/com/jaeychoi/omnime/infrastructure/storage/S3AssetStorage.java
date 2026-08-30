package com.jaeychoi.omnime.infrastructure.storage;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class S3AssetStorage implements AssetStorage {

    private final S3Presigner presigner;
    private final StorageProperties properties;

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

    /**
     * 업로드가 끝난 파일을 앱이 여는 주소.
     *
     * <p>S3 API 엔드포인트를 그대로 쓰면 안 된다 — 그쪽은 서명을 요구하므로 공개 주소가 아니다.
     * 그래서 공개 도메인은 따로 설정으로 받는다(R2는 r2.dev 하위 도메인이나 연결한 커스텀 도메인).
     * 설정이 없으면 AWS S3 형식으로 만든다.
     */
    @Override
    public URI publicUrl(String objectKey) {
        if (properties.publicBaseUrl() != null) {
            return URI.create("%s/%s".formatted(properties.publicBaseUrl(), objectKey));
        }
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
