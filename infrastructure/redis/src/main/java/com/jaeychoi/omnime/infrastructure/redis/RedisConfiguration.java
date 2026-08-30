package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;

@Configuration
public class RedisConfiguration {

    @Bean
    AuthorizationRequestStore authorizationRequestStore(
            StringRedisTemplate redisTemplate, @Value("${integration.state-ttl}") Duration ttl) {
        return new RedisAuthorizationRequestStore(redisTemplate, ttl);
    }

    @Bean
    RefreshTokenStore refreshTokenStore(
            StringRedisTemplate redisTemplate, @Value("${security.jwt.refresh-token-ttl}") Duration ttl) {
        return new RedisRefreshTokenStore(redisTemplate, ttl, Clock.systemUTC());
    }
}
