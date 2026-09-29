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

import com.jaeychoi.omnime.domain.integration.message.membership.RoomMemberKey;

/** "있다"와 "없다"를 모두 기억하고, 수명이 걸리고, 좌표를 키에 그대로 적지 않는다. 실제 Redis로 돌린다. */
class RedisRoomMembershipMemoryTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Duration RETENTION = Duration.ofMinutes(10);
    private static final UUID CONNECTION = UUID.fromString("0198c9a0-0000-7000-8000-000000000001");
    private static final RoomMemberKey KEY = new RoomMemberKey("webex", "room-1", CONNECTION);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisRoomMembershipMemory memory;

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
        memory = new RedisRoomMembershipMemory(redis, RETENTION);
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
    void remembersBothAnswers() {
        RoomMemberKey left = new RoomMemberKey("webex", "room-1", UUID.randomUUID());

        memory.remember(KEY, true);
        memory.remember(left, false);

        assertThat(memory.recall(KEY)).contains(true);
        assertThat(memory.recall(left)).contains(false);
        assertThat(memory.recall(new RoomMemberKey("webex", "room-2", CONNECTION)))
                .isEmpty();
    }

    @Test
    void expiresTheAnswerWithTheConfiguredRetention() {
        memory.remember(KEY, false);

        Long ttl = redis.getExpire(RedisRoomMembershipMemory.redisKey(KEY));

        assertThat(ttl).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(RETENTION.toSeconds());
    }

    @Test
    void keysTheAnswerWithoutWritingTheIdsDown() {
        String key = RedisRoomMembershipMemory.redisKey(KEY);

        assertThat(key).doesNotContain("room-1").doesNotContain(CONNECTION.toString());
    }
}
