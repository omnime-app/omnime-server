package com.jaeychoi.omnime.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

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
                new StorageProperties("omnime-assets", "ap-northeast-2", "dummy-access", "dummy-secret", null));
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

    @Test
    void publicUrlContainsTheBucketRegionAndKeyWithoutSigning() {
        var url = storage.publicUrl("user-1/asset-1.jpg");

        assertThat(url.toString())
                .contains("omnime-assets")
                .contains("ap-northeast-2")
                .contains("user-1/asset-1.jpg");
    }
}
