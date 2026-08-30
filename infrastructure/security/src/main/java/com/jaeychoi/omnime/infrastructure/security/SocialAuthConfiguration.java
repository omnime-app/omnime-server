package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.util.concurrent.TimeUnit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;

@Configuration
@EnableCaching
@EnableConfigurationProperties(SocialProperties.class)
public class SocialAuthConfiguration {

    @Bean
    CacheManager socialCacheManager(SocialProperties properties) {
        CaffeineCacheManager manager = new CaffeineCacheManager(JwkSetCache.CACHE_NAME);
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(properties.jwkCache().ttl().toMillis(), TimeUnit.MILLISECONDS));
        return manager;
    }

    @Bean
    JwkSetFetcher jwkSetFetcher(RestClient.Builder builder) {
        return new HttpJwkSetFetcher(builder.build());
    }

    @Bean
    JwkSetCache jwkSetCache(JwkSetFetcher fetcher, SocialProperties properties) {
        return new JwkSetCache(fetcher, properties, Clock.systemUTC());
    }

    @Bean
    SocialIdTokenVerifier socialIdTokenVerifier(JwkSetCache jwkSetCache, SocialProperties properties) {
        return new OidcIdTokenVerifier(jwkSetCache, properties, Clock.systemUTC());
    }
}
