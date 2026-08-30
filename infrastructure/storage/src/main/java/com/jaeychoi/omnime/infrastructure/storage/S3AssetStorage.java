package com.jaeychoi.omnime.infrastructure.storage;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.time.Duration;

import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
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
    public PresignedUpload presignedUpload(
            String objectKey, String mimeType, long maxSizeBytes, Duration ttl, AssetVisibility visibility) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucketFor(visibility))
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
     * 업로드가 끝난 객체를 읽는 presigned GET URL.
     *
     * <p><b>공개 주소를 만들지 않는다.</b> R2는 객체 단위 ACL이 없고 공개 여부가 버킷 단위 설정이라,
     * 버킷을 공개로 두면 그 안의 업로드가 <b>전부</b> 함께 공개된다. 사용자가 올리는 것은 대화
     * 스크린샷이므로 그럴 수 없다. 이 주소가 필요한 이유는 AI 제공자가 이미지를 직접 가져가기
     * 때문이고, 그건 서명된 주소로도 된다 — 대신 만료된다.
     *
     * <p>수명은 업로드용보다 길다. 해석이 큐에 실려 나중에 재시도될 수 있어서다.
     */
    @Override
    public URI readUrl(String objectKey, AssetVisibility visibility) {
        if (visibility == AssetVisibility.PUBLIC) {
            return URI.create("%s/%s".formatted(requirePublicBaseUrl(), objectKey));
        }

        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(properties.readUrlTtl())
                .getObjectRequest(getObjectRequest)
                .build();

        return toUri(presigner.presignGetObject(presignRequest).url());
    }

    /**
     * 공개 자산은 다른 버킷에 놓인다. R2는 객체 단위 ACL이 없고 공개 여부가 버킷 단위라 섞을 수 없다.
     *
     * <p>설정이 없는데 공개 자산을 다루려 하면 조용히 비공개 버킷에 넣지 않고 즉시 실패한다 — 그렇게
     * 넣으면 열리지 않는 주소를 앱에 돌려주고 원인을 나중에 찾게 된다.
     */
    private String bucketFor(AssetVisibility visibility) {
        if (visibility != AssetVisibility.PUBLIC) {
            return properties.bucket();
        }
        if (properties.publicBucket() == null) {
            throw new IllegalStateException("STORAGE_PUBLIC_BUCKET must be set to store a public asset");
        }
        return properties.publicBucket();
    }

    private String requirePublicBaseUrl() {
        if (properties.publicBaseUrl() == null) {
            throw new IllegalStateException("STORAGE_PUBLIC_BASE_URL must be set to serve a public asset");
        }
        return properties.publicBaseUrl();
    }

    private static URI toUri(PresignedPutObjectRequest presigned) {
        return toUri(presigned.url());
    }

    private static URI toUri(URL url) {
        try {
            return url.toURI();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("storage returned a malformed presigned URL", e);
        }
    }
}
