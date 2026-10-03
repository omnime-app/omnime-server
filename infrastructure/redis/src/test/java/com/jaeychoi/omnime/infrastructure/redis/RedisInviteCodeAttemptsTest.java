package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** 틀린 코드 수는 창의 첫 시도가 수명을 걸고, 한도에 닿으면 막고, 사람마다 따로 센다. */
class RedisInviteCodeAttemptsTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisInviteCodeAttempts attempts;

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
        attempts = new RedisInviteCodeAttempts(redis, 3, WINDOW);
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
    void blocksOnceTheFailuresReachTheLimitAndCountsEachPersonApart() {
        UUID me = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        attempts.recordFailure(me);
        attempts.recordFailure(me);
        assertThat(attempts.exhausted(me)).isFalse();
        attempts.recordFailure(me);

        assertThat(attempts.exhausted(me)).isTrue();
        assertThat(attempts.exhausted(other)).isFalse();
    }

    /** 창은 첫 시도에서 열린다. 셀 때마다 수명을 다시 걸면 꾸준히 틀리는 사람의 창이 끝나지 않는다. */
    @Test
    void opensTheWindowOnTheFirstFailureOnly() {
        UUID me = UUID.randomUUID();
        attempts.recordFailure(me);
        redis.expire(RedisInviteCodeAttempts.redisKey(me), Duration.ofSeconds(30));

        attempts.recordFailure(me);

        assertThat(redis.getExpire(RedisInviteCodeAttempts.redisKey(me))).isBetween(1L, 30L);
    }

    @Test
    void healsAKeyThatLostItsWindow() {
        UUID me = UUID.randomUUID();
        redis.opsForValue().set(RedisInviteCodeAttempts.redisKey(me), "1");

        attempts.recordFailure(me);

        assertThat(redis.getExpire(RedisInviteCodeAttempts.redisKey(me)))
                .isGreaterThan(0L)
                .isLessThanOrEqualTo(WINDOW.toSeconds());
    }
}
