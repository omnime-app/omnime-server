package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.nimbusds.jose.jwk.JWKSet;

/**
 * {@link JwkSetCache}의 캐시 애너테이션이 실제 프록시를 타는지 검증한다. 클래스와 메서드 가시성이
 * 잘못되면 애너테이션이 조용히 무시되고 매 요청마다 제공자를 호출하게 되므로, 단위 테스트가 아니라
 * 컨텍스트로 확인한다.
 */
@SpringJUnitConfig(JwkSetCacheSpringTest.TestConfig.class)
class JwkSetCacheSpringTest {

    @Autowired
    private JwkSetCache cache;

    @Autowired
    private AtomicInteger fetches;

    @Test
    void cachesPerProviderAndRefetchesOnlyAfterEvict() {
        cache.get(SocialProvider.NAVER);
        cache.get(SocialProvider.NAVER);
        assertThat(fetches).as("두 번째 호출은 캐시에서 나와야 한다").hasValue(1);

        cache.get(SocialProvider.KAKAO);
        assertThat(fetches).as("제공자별로 따로 캐시된다").hasValue(2);

        cache.evict(SocialProvider.NAVER);
        cache.get(SocialProvider.NAVER);
        assertThat(fetches).as("비운 뒤에는 다시 받아야 한다").hasValue(3);

        cache.get(SocialProvider.KAKAO);
        assertThat(fetches).as("다른 제공자 캐시는 남아 있어야 한다").hasValue(3);
    }

    @Test
    void skipsForcedRefreshWithinMinimumInterval() {
        assertThat(cache.allowForcedRefresh(SocialProvider.APPLE)).isTrue();
        assertThat(cache.allowForcedRefresh(SocialProvider.APPLE)).isFalse();
        assertThat(cache.allowForcedRefresh(SocialProvider.GOOGLE)).isTrue();
    }

    @Configuration
    @EnableCaching
    static class TestConfig {

        @Bean
        AtomicInteger fetches() {
            return new AtomicInteger();
        }

        @Bean
        SocialProperties socialProperties() {
            SocialProperties.Provider provider = new SocialProperties.Provider(
                    "https://example.com", URI.create("https://example.com/jwks"), List.of("aud"));
            return new SocialProperties(
                    Map.of(
                            SocialProvider.NAVER, provider,
                            SocialProvider.KAKAO, provider,
                            SocialProvider.APPLE, provider,
                            SocialProvider.GOOGLE, provider),
                    new SocialProperties.JwkCache(Duration.ofHours(6), Duration.ofMinutes(1)),
                    Duration.ofSeconds(60));
        }

        @Bean
        CacheManager cacheManager() {
            CaffeineCacheManager manager = new CaffeineCacheManager(JwkSetCache.CACHE_NAME);
            manager.setCaffeine(Caffeine.newBuilder().expireAfterWrite(6, TimeUnit.HOURS));
            return manager;
        }

        @Bean
        JwkSetCache jwkSetCache(AtomicInteger fetches, SocialProperties properties) {
            return new JwkSetCache(
                    uri -> {
                        fetches.incrementAndGet();
                        return new JWKSet();
                    },
                    properties,
                    Clock.systemUTC());
        }
    }
}
