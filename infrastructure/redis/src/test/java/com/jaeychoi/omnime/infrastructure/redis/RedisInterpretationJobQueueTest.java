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
 * 큐가 실제로 FIFO인지, 비었을 때 워커를 영원히 붙잡지 않는지는 인메모리 페이크로 확인되지 않는다.
 * 실제 Redis로 돌린다.
 */
class RedisInterpretationJobQueueTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisInterpretationJobQueue queue;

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
        queue = new RedisInterpretationJobQueue(redis);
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

    /** 먼저 들어온 해석이 먼저 나가야 한다. LPUSH/BRPOP 방향이 어긋나면 조용히 LIFO가 된다. */
    @Test
    void handsOutJobsInTheOrderTheyWereQueued() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        queue.enqueue(first);
        queue.enqueue(second);

        assertThat(queue.poll(Duration.ofSeconds(1))).contains(first);
        assertThat(queue.poll(Duration.ofSeconds(1))).contains(second);
    }

    /** 비어 있으면 타임아웃까지만 기다린다. 무한정 붙잡으면 워커를 멈출 수 없다. */
    @Test
    void givesUpWhenNothingArrivesWithinTheTimeout() {
        assertThat(queue.poll(Duration.ofMillis(200))).isEmpty();
    }

    /** 같은 잡이 두 번 실려도 큐는 막지 않는다 — 중복을 거르는 것은 선점(claim)의 일이다. */
    @Test
    void carriesTheSameJobTwiceWithoutComplaining() {
        UUID jobId = UUID.randomUUID();

        queue.enqueue(jobId);
        queue.enqueue(jobId);

        assertThat(queue.poll(Duration.ofSeconds(1))).contains(jobId);
        assertThat(queue.poll(Duration.ofSeconds(1))).contains(jobId);
    }

    /** 우리가 넣은 값이 아니면 워커를 세우지 않고 그 하나만 버린다. */
    @Test
    void dropsAValueThatIsNotAJobId() {
        redis.opsForList().leftPush("omnime:interpretation:jobs", "not-a-uuid");

        assertThat(queue.poll(Duration.ofSeconds(1))).isEmpty();
    }
}
