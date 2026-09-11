package com.jaeychoi.omnime.infrastructure.storage;

import java.net.URI;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.asset.AssetStorage;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfiguration {

    /**
     * 서명 계산에만 쓰인다 — 자격증명이 비어 있어도(더미) 생성 자체는 실패하지 않는다.
     *
     * <p>엔드포인트를 주면 S3 호환 저장소로 보낸다. 주소 방식은 SDK 기본값인 virtual-hosted를
     * 그대로 쓴다 — R2 문서의 presigned 예제가 {@code https://<bucket>.<account>.r2.cloudflarestorage.com/<key>}
     * 형태다. path-style을 강제하지 않는다.
     */
    @Bean(destroyMethod = "close")
    S3Presigner s3Presigner(StorageProperties properties) {
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(credentials(properties));
        if (properties.endpoint() != null) {
            builder.endpointOverride(URI.create(properties.endpoint()));
        }
        return builder.build();
    }

    /**
     * 파일을 지울 때만 쓴다. 서명기와 달리 실제로 저장소에 요청을 보낸다. 주소·자격증명은 서명기와 같다 —
     * 올린 곳과 지우는 곳이 달라지면 안 된다.
     */
    @Bean(destroyMethod = "close")
    S3Client s3Client(StorageProperties properties) {
        var builder =
                S3Client.builder().region(Region.of(properties.region())).credentialsProvider(credentials(properties));
        if (properties.endpoint() != null) {
            builder.endpointOverride(URI.create(properties.endpoint()));
        }
        return builder.build();
    }

    @Bean
    AssetStorage assetStorage(S3Presigner presigner, S3Client client, StorageProperties properties) {
        return new S3AssetStorage(presigner, client, properties);
    }

    private static StaticCredentialsProvider credentials(StorageProperties properties) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
    }
}
