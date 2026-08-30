package com.jaeychoi.omnime.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * {@code ${VAR:기본값}}은 변수가 없을 때만 기본값을 쓴다. {@code .env}에 {@code STORAGE_REGION=}처럼
 * 값 없이 적으면 빈 문자열이 그대로 들어오므로, 정규화가 설정 파일이 아니라 여기 있어야 한다.
 */
class StoragePropertiesTest {

    @Test
    void blankRegionBecomesAutoBecauseThatIsWhatR2Wants() {
        assertThat(properties("", null, null).region()).isEqualTo("auto");
        assertThat(properties(null, null, null).region()).isEqualTo("auto");
        assertThat(properties("   ", null, null).region()).isEqualTo("auto");
    }

    @Test
    void aRealRegionIsKept() {
        assertThat(properties("ap-northeast-2", null, null).region()).isEqualTo("ap-northeast-2");
    }

    /** 엔드포인트가 빈 문자열이면 "설정하지 않음"이다. 그대로 두면 SDK가 빈 URI로 붙으려 한다. */
    @Test
    void blankEndpointAndPublicBaseUrlBecomeNull() {
        StorageProperties properties = properties(null, "", "  ");

        assertThat(properties.endpoint()).isNull();
        assertThat(properties.publicBaseUrl()).isNull();
    }

    @Test
    void publicBaseUrlLosesItsTrailingSlash() {
        assertThat(properties(null, null, "https://cdn.example.com/").publicBaseUrl())
                .isEqualTo("https://cdn.example.com");
    }

    @Test
    void blankCredentialsFallBackSoThatTheAppStillBoots() {
        StorageProperties properties = new StorageProperties("omnime", null, null, null, "", "", Duration.ofMinutes(5));

        assertThat(properties.accessKey()).isNotBlank();
        assertThat(properties.secretKey()).isNotBlank();
        assertThat(properties.uploadUrlTtl()).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void aMissingTtlFallsBackToTenMinutes() {
        assertThat(properties(null, null, null).uploadUrlTtl()).isEqualTo(Duration.ofMinutes(10));
    }

    private static StorageProperties properties(String region, String endpoint, String publicBaseUrl) {
        return new StorageProperties("omnime", region, endpoint, publicBaseUrl, "access", "secret", null);
    }
}
