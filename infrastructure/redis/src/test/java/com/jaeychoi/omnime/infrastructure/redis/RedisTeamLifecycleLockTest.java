package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** 모임 수명 작업 잠금은 한 번에 한 대만 잡고, 수명을 걸고, 자기 표식으로만 풀린다. */
class RedisTeamLifecycleLockTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Duration TTL = Duration.ofMinutes(10);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisTeamLifecycleLock lock;

    @BeforeEach
    void setUp() {
        if (!REDIS.isRunning()) {
            REDIS.start();
            connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
            connectionFactory.afterPropertiesSet();
        }
        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        lock = new RedisTeamLifecycleLock(redis);
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (REDIS.isRunning()) {
            REDIS.stop();
        }
    }

    @Test
    void letsOnlyOneInstanceHoldThePassAndExpiresIt() {
        Optional<String> first = lock.tryAcquire(TTL);

        assertThat(first).isPresent();
        assertThat(lock.tryAcquire(TTL)).as("다른 대는 이번 회차를 거른다").isEmpty();
        assertThat(redis.getExpire(RedisTeamLifecycleLock.KEY)).isBetween(1L, TTL.toSeconds());
    }

    /** 수명이 지나 남이 새로 잡은 잠금을 늦게 끝난 대가 풀면 두 대가 겹쳐 돈다. */
    @Test
    void releasesOnlyWithItsOwnToken() {
        String token = lock.tryAcquire(TTL).orElseThrow();

        lock.release("someone-else");
        assertThat(lock.tryAcquire(TTL)).isEmpty();

        lock.release(token);
        assertThat(lock.tryAcquire(TTL)).isPresent();
    }
}
