package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.jaeychoi.omnime.domain.integration.message.RoomMessageKey;

/**
 * 한 번만 통과시키는 것은 {@code SET NX}의 원자성에 달려 있다. 인메모리 페이크로는 검증되지 않으므로 실제
 * Redis로 돌린다. 수명이 지나 다시 처음이 되는 규칙은 도메인 쪽 테스트가 시계를 쥐고 본다 — 여기서는 수명이
 * 걸리는지만 본다.
 */
class RedisSeenMessageMemoryTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Duration RETENTION = Duration.ofDays(1);
    private static final RoomMessageKey KEY = new RoomMessageKey("webex", "room-1", "message-1");

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisSeenMessageMemory memory;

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
        memory = new RedisSeenMessageMemory(redis, RETENTION);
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
    void remembersAMessageTheFirstTimeOnly() {
        assertThat(memory.rememberFirstSighting(KEY)).isTrue();
        assertThat(memory.rememberFirstSighting(KEY)).isFalse();
        assertThat(memory.rememberFirstSighting(new RoomMessageKey("webex", "room-1", "message-2")))
                .isTrue();
    }

    /** Webex는 같은 메시지를 사람마다 따로 보낸다. 거의 같은 순간에 닿아도 통과하는 쪽은 하나여야 한다. */
    @Test
    void letsOnlyOneOfManyConcurrentDeliveriesThrough() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            List<Callable<Boolean>> deliveries = List.of(
                    () -> memory.rememberFirstSighting(KEY),
                    () -> memory.rememberFirstSighting(KEY),
                    () -> memory.rememberFirstSighting(KEY),
                    () -> memory.rememberFirstSighting(KEY),
                    () -> memory.rememberFirstSighting(KEY));
            long winners = pool.invokeAll(deliveries).stream()
                    .map(RedisSeenMessageMemoryTest::get)
                    .filter(Boolean::booleanValue)
                    .count();

            assertThat(winners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 싣지 못한 쪽이 지우면 다음 배달이 다시 받을 수 있다. */
    @Test
    void takesTheMessageAgainAfterItWasForgotten() {
        memory.rememberFirstSighting(KEY);

        memory.forget(KEY);

        assertThat(memory.rememberFirstSighting(KEY)).isTrue();
    }

    /** TTL이 곧 보존 기간이다. 청소 코드가 없다. */
    @Test
    void expiresTheMemoryWithTheConfiguredRetention() {
        memory.rememberFirstSighting(KEY);

        Long ttl = redis.getExpire(RedisSeenMessageMemory.redisKey(KEY));

        assertThat(ttl).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(RETENTION.toSeconds());
    }

    /** 방 id도 메시지 id도 키에 그대로 적지 않는다. 같은 좌표인지만 견줄 수 있으면 된다. */
    @Test
    void keysTheMemoryWithoutWritingTheIdsDown() {
        String key = RedisSeenMessageMemory.redisKey(KEY);

        assertThat(key).doesNotContain("room-1").doesNotContain("message-1");
        assertThat(RedisSeenMessageMemory.redisKey(new RoomMessageKey("webex", "room-1:message", "1")))
                .as("이어 붙이면 같은 문자열이 되는 두 좌표가 한 키가 되지 않는다")
                .isNotEqualTo(RedisSeenMessageMemory.redisKey(new RoomMessageKey("webex", "room-1", "message:1")));
    }

    private static <T> T get(Future<T> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
