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
        assertThat(properties("", null).region()).isEqualTo("auto");
        assertThat(properties(null, null).region()).isEqualTo("auto");
        assertThat(properties("   ", null).region()).isEqualTo("auto");
    }

    @Test
    void aRealRegionIsKept() {
        assertThat(properties("ap-northeast-2", null).region()).isEqualTo("ap-northeast-2");
    }

    /** 엔드포인트가 빈 문자열이면 "설정하지 않음"이다. 그대로 두면 SDK가 빈 URI로 붙으려 한다. */
    @Test
    void blankEndpointBecomesNull() {
        assertThat(properties(null, "").endpoint()).isNull();
        assertThat(properties(null, "   ").endpoint()).isNull();
        assertThat(properties(null, null).endpoint()).isNull();
    }

    @Test
    void blankCredentialsFallBackSoThatTheAppStillBoots() {
        StorageProperties properties =
                new StorageProperties("omnime", null, null, null, null, "", "", Duration.ofMinutes(5), null);

        assertThat(properties.accessKey()).isNotBlank();
        assertThat(properties.secretKey()).isNotBlank();
        assertThat(properties.uploadUrlTtl()).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void aMissingTtlFallsBackToTenMinutes() {
        assertThat(properties(null, null).uploadUrlTtl()).isEqualTo(Duration.ofMinutes(10));
    }

    /** 읽기 주소는 앱 화면에 실려 다닌다. 목록을 스크롤해 돌아왔을 때 죽어 있으면 사진이 빈칸이 된다. */
    @Test
    void aMissingReadTtlFallsBackToADay() {
        assertThat(properties(null, null).readUrlTtl()).isEqualTo(Duration.ofHours(24));
    }

    private static StorageProperties properties(String region, String endpoint) {
        return new StorageProperties("omnime", null, null, region, endpoint, "access", "secret", null, null);
    }
}
