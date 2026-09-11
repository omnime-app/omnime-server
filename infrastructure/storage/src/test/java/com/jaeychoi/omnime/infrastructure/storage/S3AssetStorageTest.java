package com.jaeychoi.omnime.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * {@code S3Presigner}는 서명을 로컬에서 계산할 뿐 S3로 네트워크 호출을 하지 않는다. 더미 자격증명으로도
 * 실제 URL을 만들 수 있다는 걸 이용해 오프라인으로 검증한다.
 */
class S3AssetStorageTest {

    private S3Presigner presigner;
    /** 발급 시험은 이것을 부르지 않는다. 만들어도 네트워크로 나가지 않는다. */
    private S3Client client;

    private S3AssetStorage storage;

    @BeforeEach
    void setUp() {
        presigner = S3Presigner.builder()
                .region(Region.AP_NORTHEAST_2)
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create("dummy-access", "dummy-secret")))
                .build();
        client = S3Client.builder()
                .region(Region.AP_NORTHEAST_2)
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create("dummy-access", "dummy-secret")))
                .build();
        storage = new S3AssetStorage(
                presigner,
                client,
                new StorageProperties(
                        "omnime-assets",
                        null,
                        null,
                        "ap-northeast-2",
                        null,
                        "dummy-access",
                        "dummy-secret",
                        null,
                        null));
    }

    @AfterEach
    void tearDown() {
        presigner.close();
        client.close();
    }

    @Test
    void presignedUrlCarriesTheBucketAndObjectKey() {
        PresignedUpload upload = storage.presignedUpload(
                "user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10), AssetVisibility.PRIVATE);

        assertThat(upload.uploadUrl().getHost()).contains("omnime-assets");
        assertThat(upload.uploadUrl().getPath()).contains("user-1/asset-1.jpg");
    }

    @Test
    void presignedUrlExpiresAroundTheRequestedTtl() {
        Instant before = Instant.now();

        PresignedUpload upload = storage.presignedUpload(
                "user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10), AssetVisibility.PRIVATE);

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
                    client,
                    new StorageProperties(
                            "omnime",
                            null,
                            null,
                            "auto",
                            "https://account123.r2.cloudflarestorage.com",
                            "dummy-access",
                            "dummy-secret",
                            null,
                            null));

            var url = storage.presignedUpload(
                            "user-1/asset-1.jpg", "image/jpeg", 1024, Duration.ofMinutes(10), AssetVisibility.PRIVATE)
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
        Instant before = Instant.now();

        var read = storage.presignedRead("user-1/asset-1.jpg", AssetVisibility.PRIVATE);

        assertThat(read.url().getHost()).contains("omnime-assets");
        assertThat(read.url().getPath()).contains("user-1/asset-1.jpg");
        assertThat(read.url().getQuery())
                .as("서명이 붙어 있어야 한다. 없으면 공개 주소를 내주고 있는 것이다")
                .contains("X-Amz-Signature")
                .contains("X-Amz-Expires");
        assertThat(read.expiresAt())
                .as("만료 시각을 함께 줘야 앱이 그때까지만 주소를 들고 있을 수 있다")
                .isAfter(before.plus(Duration.ofHours(23)))
                .isBefore(before.plus(Duration.ofHours(25)));
    }

    /** 공개 자산은 다른 버킷에 놓인다. R2는 한 버킷 안에서 일부만 공개할 수 없다. */
    @Test
    void publicAssetsGoToThePublicBucketAndGetAPermanentUrl() {
        var storage = new S3AssetStorage(
                presigner,
                client,
                new StorageProperties(
                        "omnime",
                        "omnime-public",
                        "https://cdn.example.com/",
                        "ap-northeast-2",
                        null,
                        "dummy-access",
                        "dummy-secret",
                        null,
                        null));

        assertThat(storage.presignedUpload(
                                "icons/slack.png", "image/png", 1024, Duration.ofMinutes(10), AssetVisibility.PUBLIC)
                        .uploadUrl()
                        .getHost())
                .as("업로드도 공개 버킷을 가리켜야 한다")
                .contains("omnime-public");

        assertThat(storage.presignedRead("icons/slack.png", AssetVisibility.PUBLIC))
                .as("공개 자산은 서명 없이 영구 주소다. 베이스 끝의 /로 //가 되지 않고, 만료가 없다")
                .satisfies(read -> {
                    assertThat(read.url()).hasToString("https://cdn.example.com/icons/slack.png");
                    assertThat(read.expiresAt()).isNull();
                });
    }

    /**
     * 설정이 없는데 공개 자산을 다루면 조용히 비공개 버킷에 넣지 않는다. 그렇게 넣으면 열리지 않는
     * 주소를 앱에 돌려주고 원인을 나중에 찾게 된다.
     */
    @Test
    void aPublicAssetWithoutAPublicBucketFailsLoudly() {
        assertThatThrownBy(() -> storage.presignedUpload(
                        "icons/slack.png", "image/png", 1024, Duration.ofMinutes(10), AssetVisibility.PUBLIC))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("STORAGE_PUBLIC_BUCKET");

        assertThatThrownBy(() -> storage.presignedRead("icons/slack.png", AssetVisibility.PUBLIC))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("STORAGE_PUBLIC_BASE_URL");
    }

    /** 설정하지 않으면 하루다. 앱 화면에 실려 다니는 주소라 목록을 돌아왔을 때 죽어 있으면 안 된다. */
    @Test
    void readUrlDefaultsToADay() {
        assertThat(storage.presignedRead("user-1/asset-1.jpg", AssetVisibility.PRIVATE)
                        .url()
                        .getQuery())
                .contains("X-Amz-Expires=86400");
    }

    @Test
    void readUrlUsesTheConfiguredTtl() {
        var storageWithShortTtl = new S3AssetStorage(
                presigner,
                client,
                new StorageProperties(
                        "omnime-assets",
                        null,
                        null,
                        "ap-northeast-2",
                        null,
                        "dummy-access",
                        "dummy-secret",
                        null,
                        Duration.ofMinutes(30)));

        assertThat(storageWithShortTtl
                        .presignedRead("user-1/asset-1.jpg", AssetVisibility.PRIVATE)
                        .url()
                        .getQuery())
                .contains("X-Amz-Expires=1800");
    }
}
