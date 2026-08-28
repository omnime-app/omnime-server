package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.user.RefreshTokenStore;

@Configuration
public class RedisConfiguration {

    @Bean
    RefreshTokenStore refreshTokenStore(
            StringRedisTemplate redisTemplate, @Value("${security.jwt.refresh-token-ttl}") Duration ttl) {
        return new RedisRefreshTokenStore(redisTemplate, ttl, Clock.systemUTC());
    }
}
