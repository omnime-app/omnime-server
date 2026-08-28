package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.user.SocialProvider;

/**
 * 제공자별 OIDC 설정.
 *
 * <p>{@code audiences}가 목록인 이유는 같은 제공자라도 플랫폼마다 client id가 다르기 때문이다.
 * (예: Apple은 네이티브 SDK를 쓰면 aud가 앱 번들 ID다.)
 */
@ConfigurationProperties(prefix = "social")
public record SocialProperties(Map<SocialProvider, Provider> providers, JwkCache jwkCache, Duration clockSkew) {

    public record Provider(String issuer, URI jwksUri, List<String> audiences) {}

    /**
     * {@code minRefreshInterval}은 강제 갱신의 최소 간격이다. 없으면 아무 kid나 넣은 토큰을
     * 반복 전송해 우리 서버가 제공자를 두들기게 만드는 증폭 공격이 가능하다.
     */
    public record JwkCache(Duration ttl, Duration minRefreshInterval) {}

    public Provider provider(SocialProvider provider) {
        Provider config = providers.get(provider);
        if (config == null) {
            throw new IllegalStateException("No configuration for social provider: " + provider);
        }
        return config;
    }
}
