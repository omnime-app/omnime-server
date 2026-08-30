package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventPublisher;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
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

    @Bean
    InterpretationJobQueue interpretationJobQueue(StringRedisTemplate redisTemplate) {
        return new RedisInterpretationJobQueue(redisTemplate);
    }

    /**
     * 사건이 프로세스 안에서 곧바로 전달되지 않고 Redis를 지나간다. 지금은 발행하는 워커와 구독하는
     * API가 같은 프로세스지만, 이렇게 두어야 워커를 떼어낼 때 이 배선이 바뀌지 않는다.
     */
    @Bean
    InterpretationEventPublisher interpretationEventPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${interpretation.events.channel}") String channel) {
        return new RedisInterpretationEventPublisher(redisTemplate, objectMapper, channel);
    }

    @Bean
    InterpretationEventSubscriber interpretationEventSubscriber(
            RedisMessageListenerContainer listeners,
            ObjectMapper objectMapper,
            @Value("${interpretation.events.channel}") String channel) {
        return new RedisInterpretationEventSubscriber(listeners, objectMapper, channel);
    }

    @Bean(destroyMethod = "destroy")
    RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }
}
