package com.jaeychoi.omnime.infrastructure.storage;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.time.Duration;

import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.PresignedRead;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/**
 * {@code S3Presigner}로 서명만 계산한다 — 발급 시점에 S3로 네트워크 호출을 하지 않는다. 저장소로 요청이
 * 나가는 것은 삭제뿐이다.
 *
 * <p>{@code contentLength}를 {@code PutObjectRequest}에 실어 서명에 포함시킨다. 클라이언트가 다른
 * 크기의 본문으로 PUT하면 서명이 맞지 않아 S3가 요청을 거부한다 — presigned 조건으로 최대 크기를
 * 강제하는 실질적인 수단이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class S3AssetStorage implements AssetStorage {

    /** 없는 객체를 지우라고 했을 때 저장소가 돌려줄 수 있는 오류 코드. 지울 것이 이미 없으니 성공이다. */
    private static final String NO_SUCH_KEY = "NoSuchKey";

    private final S3Presigner presigner;
    private final S3Client client;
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
     * <p>수명은 업로드용보다 훨씬 길다. 해석이 큐에 실려 나중에 재시도될 수 있고, 앱이 원본 사진을
     * 다시 볼 때 이 주소를 그대로 다시 쓰기 때문이다.
     *
     * <p><b>서명은 여기서 로컬 계산으로 끝난다.</b> 저장소로 나가는 호출이 없으므로 발급 자체는 싸다.
     * 그런데도 {@code AssetReadUrlCache}가 이것을 캐시하는 이유는 비용이 아니라 <b>같은 객체에 같은
     * 주소를 주기 위해서다</b> — 매번 새 서명을 주면 클라이언트의 이미지 캐시가 매번 빗나간다.
     */
    @Override
    public PresignedRead presignedRead(String objectKey, AssetVisibility visibility) {
        if (visibility == AssetVisibility.PUBLIC) {
            // 공개 자산은 만료가 없다. 만료 시각이 비어 있는 것이 "죽지 않는 주소"의 표현이다.
            return new PresignedRead(URI.create("%s/%s".formatted(requirePublicBaseUrl(), objectKey)), null);
        }

        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(properties.readUrlTtl())
                .getObjectRequest(getObjectRequest)
                .build();

        PresignedGetObjectRequest presigned = presigner.presignGetObject(presignRequest);
        return new PresignedRead(toUri(presigned.url()), presigned.expiration());
    }

    /**
     * 없는 객체만 성공으로 삼는다. 버킷이 없거나 권한이 없는 것까지 삼키면, 파일은 그대로 남았는데 부르는
     * 쪽은 지웠다고 믿고 그 파일을 가리키던 행을 지워 버린다.
     */
    @Override
    public void delete(String objectKey, AssetVisibility visibility) {
        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(bucketFor(visibility))
                .key(objectKey)
                .build();
        try {
            client.deleteObject(request);
        } catch (S3Exception failure) {
            if (failure.awsErrorDetails() == null
                    || !NO_SUCH_KEY.equals(failure.awsErrorDetails().errorCode())) {
                throw failure;
            }
        }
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
