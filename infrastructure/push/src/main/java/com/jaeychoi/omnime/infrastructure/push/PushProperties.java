package com.jaeychoi.omnime.infrastructure.push;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.notification.PushEnvironment;

/**
 * 자격증명이 없어도 기동은 돼야 한다 — {@code AiProperties}/{@code StorageProperties}와 같은 정책이다.
 * APNs 키는 유료 개발자 프로그램 가입자만 만들 수 있어서, 설정이 없는 상태가 사고가 아니라 기본이다.
 *
 * <p><b>빈 문자열을 여기서 걸러야 한다.</b> {@code ${VAR:기본값}}은 변수가 <i>없을 때만</i> 기본값을
 * 쓴다. {@code .env}에 {@code APNS_KEY_ID=}처럼 값 없이 적으면 빈 문자열이 그대로 들어와 기본값이
 * 무시된다. {@code STORAGE_REGION=}이 기동을 막은 적이 있어서 정규화를 설정 파일이 아니라 이
 * 생성자가 한다.
 */
@ConfigurationProperties(prefix = "push")
public record PushProperties(Apns apns) {

    public PushProperties {
        apns = apns == null ? Apns.unconfigured() : apns;
    }

    public record Apns(
            Boolean enabled,
            String keyId,
            String teamId,
            String privateKey,
            String topic,
            PushEnvironment environment,
            Duration tokenRefreshInterval) {

        /** 아직 어떤 환경으로 등록할지 모르는 토큰에 붙일 기본값. 개발 빌드만 존재하는 지금은 sandbox다. */
        private static final PushEnvironment DEFAULT_ENVIRONMENT = PushEnvironment.SANDBOX;

        /**
         * APNs는 20분보다 자주 갱신한 인증 토큰을 거절하고({@code TooManyProviderTokenUpdates}) 한
         * 시간이 지난 토큰도 거절한다({@code ExpiredProviderToken}). 두 벽 사이에서 어느 쪽에도 붙지
         * 않는 값을 고른다.
         */
        private static final Duration DEFAULT_TOKEN_REFRESH_INTERVAL = Duration.ofMinutes(50);

        public Apns {
            enabled = enabled != null && enabled;
            keyId = blankToNull(keyId);
            teamId = blankToNull(teamId);
            privateKey = blankToNull(privateKey);
            topic = blankToNull(topic);
            environment = environment == null ? DEFAULT_ENVIRONMENT : environment;
            tokenRefreshInterval = tokenRefreshInterval == null ? DEFAULT_TOKEN_REFRESH_INTERVAL : tokenRefreshInterval;
        }

        static Apns unconfigured() {
            return new Apns(false, null, null, null, null, null, null);
        }

        /**
         * 켜져 있고 네 값이 모두 있을 때만 보낼 수 있다. 스위치만 켜고 값이 비어 있으면 켜지지 않은
         * 것으로 본다 — 그 상태로 어댑터를 만들면 첫 발송에서야 실패하고, 그때는 이미 알림을 기다리는
         * 사용자가 있다.
         */
        public boolean configured() {
            return enabled && keyId != null && teamId != null && privateKey != null && topic != null;
        }

        private static String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }

        /** 비밀값이 로그로 새지 않게 한다. record의 기본 {@code toString}은 모든 필드를 찍는다. */
        @Override
        public String toString() {
            return "Apns[enabled=" + enabled + ", topic=" + topic + ", environment=" + environment + ", configured="
                    + configured() + "]";
        }
    }
}
