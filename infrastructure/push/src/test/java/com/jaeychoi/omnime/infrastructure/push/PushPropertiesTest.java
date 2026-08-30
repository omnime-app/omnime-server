package com.jaeychoi.omnime.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.PushEnvironment;

/**
 * {@code ${VAR:기본값}}은 변수가 없을 때만 기본값을 쓴다. {@code .env}에 {@code APNS_KEY_ID=}처럼 값
 * 없이 적으면 빈 문자열이 그대로 들어오므로, 정규화가 설정 파일이 아니라 여기 있어야 한다.
 * {@code STORAGE_REGION=}이 기동을 막은 적이 있다.
 */
class PushPropertiesTest {

    @Test
    void isNotConfiguredWhenEveryValueCameInEmpty() {
        PushProperties.Apns apns = apns(true, "", "", "", "");

        assertThat(apns.configured()).isFalse();
        assertThat(apns.keyId()).isNull();
        assertThat(apns.privateKey()).isNull();
    }

    /** 스위치만 켜고 값이 비어 있으면 켜지지 않은 것으로 본다. 첫 발송에서야 실패하는 것보다 낫다. */
    @Test
    void isNotConfiguredWhenTheSwitchIsOnButAValueIsMissing() {
        assertThat(apns(true, "key", "team", "-----BEGIN PRIVATE KEY-----", null)
                        .configured())
                .isFalse();
    }

    /** 값이 다 있어도 스위치가 꺼져 있으면 보내지 않는다. 켜는 순서는 자격증명 다음이다. */
    @Test
    void isNotConfiguredWhileTheSwitchIsOff() {
        assertThat(apns(false, "key", "team", "pem", "com.jaeychoi.omnime").configured())
                .isFalse();
        assertThat(apns(null, "key", "team", "pem", "com.jaeychoi.omnime").configured())
                .isFalse();
    }

    @Test
    void isConfiguredOnceEveryValueIsThere() {
        assertThat(apns(true, "key", "team", "pem", "com.jaeychoi.omnime").configured())
                .isTrue();
    }

    @Test
    void fallsBackToSandboxAndTheSafeRefreshIntervalWhenNothingIsSet() {
        PushProperties.Apns apns = new PushProperties(null).apns();

        assertThat(apns.environment()).isEqualTo(PushEnvironment.SANDBOX);
        assertThat(apns.tokenRefreshInterval()).isEqualTo(Duration.ofMinutes(50));
        assertThat(apns.configured()).isFalse();
    }

    /** 비밀값이 로그로 새지 않아야 한다. 이 record는 기동 경고에 그대로 실린다. */
    @Test
    void doesNotPutTheKeyInToString() {
        String printed = apns(true, "key-id", "team-id", "-----BEGIN PRIVATE KEY-----secret", "com.jaeychoi.omnime")
                .toString();

        assertThat(printed).doesNotContain("secret").doesNotContain("key-id").doesNotContain("team-id");
    }

    private static PushProperties.Apns apns(
            Boolean enabled, String keyId, String teamId, String privateKey, String topic) {
        return new PushProperties(new PushProperties.Apns(enabled, keyId, teamId, privateKey, topic, null, null))
                .apns();
    }
}
