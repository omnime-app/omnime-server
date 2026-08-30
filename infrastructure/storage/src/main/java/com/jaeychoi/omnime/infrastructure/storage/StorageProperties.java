package com.jaeychoi.omnime.infrastructure.storage;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 자격증명이 비어 있어도(로컬/CI) 기동은 돼야 한다 — {@code AiProperties}와 같은 정책이다.
 *
 * <p>{@code S3Presigner}는 서명 계산에 빈 문자열이 아닌 값을 요구하므로, 비어 있으면 더미 값으로
 * 대체한다. 실제 업로드는 안 되지만(저장소가 거부한다) presign 자체는 오프라인으로 계산된다.
 *
 * <p><b>빈 문자열을 여기서 걸러야 한다.</b> {@code ${VAR:기본값}}은 변수가 <i>없을 때만</i> 기본값을
 * 쓴다. {@code .env}에 {@code STORAGE_REGION=}처럼 값 없이 적으면 빈 문자열이 그대로 들어와 기본값이
 * 무시된다 — 그래서 정규화를 설정 파일이 아니라 이 생성자가 한다.
 */
@ConfigurationProperties(prefix = "storage")
public record StorageProperties(
        String bucket,
        String publicBucket,
        String publicBaseUrl,
        String region,
        String endpoint,
        String accessKey,
        String secretKey,
        Duration uploadUrlTtl,
        Duration readUrlTtl) {

    private static final String LOCAL_DUMMY_CREDENTIAL = "local";

    /**
     * R2는 region을 쓰지 않고 {@code auto}를 요구한다. AWS SDK는 region 객체 자체는 있어야 하므로
     * 비어 있을 때 여기로 채운다.
     */
    static final String DEFAULT_REGION = "auto";

    /**
     * 읽기 주소의 수명. 업로드용(분 단위)과 달리 하루인 이유는 이 주소가 앱의 화면에 그대로 실려
     * 다니기 때문이다 — 목록을 스크롤해 돌아왔을 때 주소가 죽어 있으면 사진이 빈칸으로 그려진다.
     */
    static final Duration DEFAULT_READ_URL_TTL = Duration.ofHours(24);

    public StorageProperties {
        if (uploadUrlTtl == null) {
            uploadUrlTtl = Duration.ofMinutes(10);
        }
        if (readUrlTtl == null) {
            readUrlTtl = DEFAULT_READ_URL_TTL;
        }
        region = isBlank(region) ? DEFAULT_REGION : region;
        endpoint = isBlank(endpoint) ? null : endpoint;
        publicBucket = isBlank(publicBucket) ? null : publicBucket;
        publicBaseUrl = isBlank(publicBaseUrl) ? null : stripTrailingSlash(publicBaseUrl);
        accessKey = isBlank(accessKey) ? LOCAL_DUMMY_CREDENTIAL : accessKey;
        secretKey = isBlank(secretKey) ? LOCAL_DUMMY_CREDENTIAL : secretKey;
    }

    /** 베이스 주소 끝의 {@code /} 유무로 이어 붙인 주소가 달라지지 않게 한다. */
    private static String stripTrailingSlash(String value) {
        String trimmed = value.strip();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
