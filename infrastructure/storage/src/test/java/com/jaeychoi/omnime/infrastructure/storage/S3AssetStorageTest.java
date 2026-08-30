package com.jaeychoi.omnime.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * {@code S3Presigner}는 서명을 로컬에서 계산할 뿐 S3로 네트워크 호출을 하지 않는다. 더미 자격증명으로도
 * 실제 URL을 만들 수 있다는 걸 이용해 오프라인으로 검증한다.
 */
class S3AssetStorageTest {

    private S3Presigner presigner;
    private S3AssetStorage storage;

    @BeforeEach
    void setUp() {
        presigner = S3Presigner.builder()
                .region(Region.AP_NORTHEAST_2)
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create("dummy-access", "dummy-secret")))
                .build();
        storage = new S3AssetStorage(
                presigner,
                new StorageProperties(
                        "omnime-assets", "ap-northeast-2", null, "dummy-access", "dummy-secret", null, null));
    }

    @AfterEach
    void tearDown() {
        presigner.close();
    }

    @Test
    void presignedUrlCarriesTheBucketAndObjectKey() {
        PresignedUpload upload =
                storage.presignedUpload("user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10));

        assertThat(upload.uploadUrl().getHost()).contains("omnime-assets");
        assertThat(upload.uploadUrl().getPath()).contains("user-1/asset-1.jpg");
    }

    @Test
    void presignedUrlExpiresAroundTheRequestedTtl() {
        Instant before = Instant.now();

        PresignedUpload upload =
                storage.presignedUpload("user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10));

        assertThat(upload.expiresAt()).isAfter(before.plus(Duration.ofMinutes(9)));
        assertThat(upload.expiresAt()).isBefore(before.plus(Duration.ofMinutes(11)));
    }

    /**
     * 엔드포인트를 주면 서명 주소가 AWS가 아니라 그쪽으로 만들어진다. 주소 방식은 SDK 기본값인
     * virtual-hosted라 버킷이 호스트 앞에 붙는다 — R2 문서의 presigned 예제와 같은 모양이다.
     */
    @Test
    void presignedUrlPointsAtTheOverriddenEndpoint() {
        try (S3Presigner r2 = S3Presigner.builder()
                .region(Region.of("auto"))
                .endpointOverride(URI.create("https://account123.r2.cloudflarestorage.com"))
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create("dummy-access", "dummy-secret")))
                .build()) {
            var storage = new S3AssetStorage(
                    r2,
                    new StorageProperties(
                            "omnime",
                            "auto",
                            "https://account123.r2.cloudflarestorage.com",
                            "dummy-access",
                            "dummy-secret",
                            null,
                            null));

            var url = storage.presignedUpload("user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10))
                    .uploadUrl();

            assertThat(url.getHost()).isEqualTo("omnime.account123.r2.cloudflarestorage.com");
            assertThat(url.getPath()).contains("user-1/asset-1.jpg");
            assertThat(url.toString()).doesNotContain("amazonaws.com");
        }
    }

    /**
     * 읽기 주소는 공개 주소가 아니라 서명된 주소다. R2는 버킷 단위로만 공개할 수 있어, 공개로 두면
     * 업로드가 전부 함께 공개된다 — 그래서 만료되는 주소를 내준다.
     */
    @Test
    void readUrlIsSignedAndCarriesTheBucketAndKey() {
        var url = storage.readUrl("user-1/asset-1.jpg");

        assertThat(url.getHost()).contains("omnime-assets");
        assertThat(url.getPath()).contains("user-1/asset-1.jpg");
        assertThat(url.getQuery())
                .as("서명이 붙어 있어야 한다. 없으면 공개 주소를 내주고 있는 것이다")
                .contains("X-Amz-Signature")
                .contains("X-Amz-Expires");
    }

    @Test
    void readUrlUsesTheConfiguredTtl() {
        var storageWithShortTtl = new S3AssetStorage(
                presigner,
                new StorageProperties(
                        "omnime-assets",
                        "ap-northeast-2",
                        null,
                        "dummy-access",
                        "dummy-secret",
                        null,
                        Duration.ofMinutes(30)));

        assertThat(storageWithShortTtl.readUrl("user-1/asset-1.jpg").getQuery()).contains("X-Amz-Expires=1800");
    }
}
