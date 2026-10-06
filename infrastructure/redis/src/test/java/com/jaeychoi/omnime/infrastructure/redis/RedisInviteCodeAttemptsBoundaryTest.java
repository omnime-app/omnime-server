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

/**
 * 틀린 코드 수(사용자마다 10분에 10번)의 경계값을 실제 Redis에서 본다. 도메인은 시도하기 <b>전에</b> {@code exhausted}를 묻고 못 찾으면
 * {@code recordFailure}를 부른다. 그래서 9번 센 뒤에는 막히지 않아야 10번째 시도를 할 수 있고, 10번 센 뒤에야 막혀야 11번째가
 * 429가 된다.
 *
 * <p>창은 첫 실패가 연다. 창이 끝나면 키가 사라져 다시 0부터다 — 창 끝 1순간 전에는 아직 막혀 있어야 한다. 맞는 코드·토큰을 세지 않는
 * 것은 도메인의 일이라 {@code InviteCodeAttemptsBoundaryTest}가 본다.
 */
class RedisInviteCodeAttemptsBoundaryTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final int LIMIT = 10;
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private final UUID me = UUID.randomUUID();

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

    /** 9번 센 뒤에는 열려 있다 — 여기서 막히면 10번째 틀린 시도를 하기도 전에 429다. */
    @Test
    void staysOpenAfterNineFailuresSoTheTenthAttemptCanBeMade() {
        RedisInviteCodeAttempts attempts = new RedisInviteCodeAttempts(redis, LIMIT, WINDOW);

        failTimes(attempts, 9);

        assertThat(attempts.exhausted(me)).as("9번 틀린 뒤 10번째 시도는 막지 않는다").isFalse();
    }

    /** 10번 센 순간 막힌다 — 11번째 시도가 429다. */
    @Test
    void closesExactlyAtTheTenthFailure() {
        RedisInviteCodeAttempts attempts = new RedisInviteCodeAttempts(redis, LIMIT, WINDOW);

        failTimes(attempts, 10);

        assertThat(attempts.exhausted(me)).isTrue();
        assertThat(redis.opsForValue().get(RedisInviteCodeAttempts.redisKey(me)))
                .isEqualTo("10");
    }

    /** 열 번째 실패도 창을 다시 걸지 않는다 — 창은 첫 실패에서 10분이고, 열 번 틀려도 그 10분 안에 풀린다. */
    @Test
    void keepsTheWindowOpenedByTheFirstFailureThroughTheTenth() {
        RedisInviteCodeAttempts attempts = new RedisInviteCodeAttempts(redis, LIMIT, WINDOW);
        attempts.recordFailure(me);
        redis.expire(RedisInviteCodeAttempts.redisKey(me), Duration.ofSeconds(60));

        failTimes(attempts, 9);

        assertThat(redis.getExpire(RedisInviteCodeAttempts.redisKey(me))).isBetween(1L, 60L);
    }

    /** 창이 끝나기 직전까지는 막혀 있고, 끝나면 키가 사라져 0부터 다시 센다. 새 창도 그 첫 실패가 연다. */
    @Test
    void staysClosedUntilTheWindowEndsAndThenStartsAgainFromZero() throws InterruptedException {
        Duration shortWindow = Duration.ofMillis(800);
        RedisInviteCodeAttempts attempts = new RedisInviteCodeAttempts(redis, LIMIT, shortWindow);
        failTimes(attempts, 10);

        assertThat(attempts.exhausted(me)).as("창 안에서는 막혀 있다").isTrue();

        waitUntilGone(RedisInviteCodeAttempts.redisKey(me), Duration.ofSeconds(5));

        assertThat(attempts.exhausted(me)).as("창이 끝나면 풀린다").isFalse();
        attempts.recordFailure(me);
        assertThat(redis.opsForValue().get(RedisInviteCodeAttempts.redisKey(me)))
                .isEqualTo("1");
        assertThat(redis.getExpire(RedisInviteCodeAttempts.redisKey(me))).isNotNegative();
        failTimes(attempts, 8);
        assertThat(attempts.exhausted(me)).as("새 창에서도 9번까지는 열려 있다").isFalse();
    }

    /** 한도가 1이면 첫 실패가 곧 한도다 — 가장 작은 설정에서도 "센 수 ≥ 한도"로 막는다. */
    @Test
    void closesAfterTheOnlyAllowedFailureWhenTheLimitIsOne() {
        RedisInviteCodeAttempts attempts = new RedisInviteCodeAttempts(redis, 1, WINDOW);

        assertThat(attempts.exhausted(me)).isFalse();
        attempts.recordFailure(me);
        assertThat(attempts.exhausted(me)).isTrue();
    }

    private void failTimes(RedisInviteCodeAttempts attempts, int times) {
        for (int i = 0; i < times; i++) {
            assertThat(attempts.exhausted(me)).as("%d번째 시도 전", i + 1).isFalse();
            attempts.recordFailure(me);
        }
    }

    private void waitUntilGone(String key, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (Boolean.TRUE.equals(redis.hasKey(key))) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("key did not expire within " + timeout);
            }
            Thread.sleep(50);
        }
    }
}
