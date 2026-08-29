package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 연동 제공자별 OAuth 설정과 토큰 암호화 키.
 *
 * <p>엔드포인트를 설정으로 받는 이유는 제공자를 코드 없이 늘리기 위해서다. 카탈로그 행을 더하고 여기에
 * 블록 하나를 더하면 새 제공자가 붙는다.
 */
@ConfigurationProperties(prefix = "integration")
public record IntegrationProperties(
        String encryptionKey, Duration stateTtl, Duration refreshLeeway, Map<String, Provider> oauth) {

    /**
     * {@code scopes}는 좁게 유지한다. {@code spark:all} 같은 포괄 스코프는 동의 화면을 무섭게 만들고
     * 개인정보처리방침이 설명해야 할 범위를 함께 넓힌다.
     */
    public record Provider(
            boolean enabled,
            String clientId,
            String clientSecret,
            URI redirectUri,
            URI authorizeUrl,
            URI tokenUrl,
            URI revokeUrl,
            URI accountUrl,
            List<String> scopes) {}

    /**
     * 자격 증명이 비어 있는지도 여기서 본다. 기동에서 막지 않는 이유는 소셜 로그인 client id와 같다 —
     * 개발·테스트 환경은 이 값들 없이도 떠야 한다. 대신 실제로 쓰는 순간 무엇이 비었는지 말해 준다.
     */
    public Provider provider(String key) {
        Provider config = oauth == null ? null : oauth.get(key);
        if (config == null || !config.enabled()) {
            throw new IllegalStateException("No enabled OAuth configuration for integration provider: " + key);
        }
        if (isBlank(config.clientId()) || isBlank(config.clientSecret()) || config.redirectUri() == null) {
            throw new IllegalStateException(
                    "integration.oauth." + key + " is enabled but client-id, client-secret or redirect-uri is missing");
        }
        return config;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 하나라도 켜져 있으면 토큰이 저장될 수 있다는 뜻이고, 그러면 암호화 키가 반드시 있어야 한다. */
    public boolean hasEnabledProvider() {
        return oauth != null && oauth.values().stream().anyMatch(Provider::enabled);
    }
}
