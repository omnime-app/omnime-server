package com.jaeychoi.omnime.infrastructure.storage;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 자격증명이 비어 있어도(로컬/CI) 기동은 돼야 한다 — {@code AiProperties}와 같은 정책이다.
 *
 * <p>{@code S3Presigner}는 서명 계산에 빈 문자열이 아닌 값을 요구하므로, 비어 있으면 더미 값으로
 * 대체한다. 실제 업로드는 안 되지만(S3가 거부한다) presign 자체는 오프라인으로 계산된다.
 */
@ConfigurationProperties(prefix = "storage")
public record StorageProperties(
        String bucket, String region, String accessKey, String secretKey, Duration uploadUrlTtl) {

    private static final String LOCAL_DUMMY_CREDENTIAL = "local";

    public StorageProperties {
        if (uploadUrlTtl == null) {
            uploadUrlTtl = Duration.ofMinutes(10);
        }
        accessKey = accessKey == null || accessKey.isBlank() ? LOCAL_DUMMY_CREDENTIAL : accessKey;
        secretKey = secretKey == null || secretKey.isBlank() ? LOCAL_DUMMY_CREDENTIAL : secretKey;
    }
}
