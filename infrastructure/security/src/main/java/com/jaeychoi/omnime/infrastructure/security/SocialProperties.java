package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

/**
 * OIDC 발급자별 설정.
 *
 * <p>키가 {@link SocialProvider} enum이 아니라 문자열인 이유는, id_token을 검증해야 하는 발급자가
 * 로그인 제공자만이 아니기 때문이다. 연동(Webex)도 같은 검증기·같은 JWKS 캐시를 쓴다. enum에 넣으면
 * 로그인할 수 있는 제공자가 함께 늘어난다.
 *
 * <p>{@code audiences}가 목록인 이유는 같은 제공자라도 플랫폼마다 client id가 다르기 때문이다.
 * (예: Apple은 네이티브 SDK를 쓰면 aud가 앱 번들 ID다.)
 */
@ConfigurationProperties(prefix = "social")
public record SocialProperties(Map<String, Provider> providers, JwkCache jwkCache, Duration clockSkew) {

    public record Provider(String issuer, URI jwksUri, List<String> audiences) {}

    /**
     * {@code minRefreshInterval}은 강제 갱신의 최소 간격이다. 없으면 아무 kid나 넣은 토큰을
     * 반복 전송해 우리 서버가 제공자를 두들기게 만드는 증폭 공격이 가능하다.
     */
    public record JwkCache(Duration ttl, Duration minRefreshInterval) {}

    public Provider provider(String providerKey) {
        Provider config = providers.get(providerKey);
        if (config == null) {
            throw new IllegalStateException("No OIDC configuration for provider: " + providerKey);
        }
        return config;
    }

    public static String keyOf(SocialProvider provider) {
        return provider.name().toLowerCase(Locale.ROOT);
    }
}
