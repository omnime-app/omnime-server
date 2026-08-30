package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;

/**
 * 사건이 프로세스 안에서 곧바로 전달되지 않고 Redis를 지나간다. 워커를 떼어냈을 때 이 경로가 그대로
 * 동작하는지는 실제 pub/sub으로만 확인된다.
 */
class RedisInterpretationEventsTest {

    private static final String CHANNEL = "omnime:test:interpretation:events";

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private RedisMessageListenerContainer listeners;
    private RedisInterpretationEventPublisher publisher;
    private RedisInterpretationEventSubscriber subscriber;

    @BeforeEach
    void setUp() {
        if (!REDIS.isRunning()) {
            REDIS.start();
            connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
            connectionFactory.afterPropertiesSet();
        }
        StringRedisTemplate redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();

        listeners = new RedisMessageListenerContainer();
        listeners.setConnectionFactory(connectionFactory);
        listeners.afterPropertiesSet();
        listeners.start();

        publisher = new RedisInterpretationEventPublisher(redis, objectMapper, CHANNEL);
        subscriber = new RedisInterpretationEventSubscriber(listeners, objectMapper, CHANNEL);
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
    void carriesAnEventFromThePublisherToTheSubscriber() throws Exception {
        BlockingQueue<InterpretationEvent> received = new ArrayBlockingQueue<>(4);
        subscriber.subscribe(received::add);
        waitForSubscription();

        InterpretationEvent sent = new InterpretationEvent(
                InterpretationEventType.SCHEDULE_CONFIRMED, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        publisher.publish(sent);

        assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(sent);
    }

    /** 잡이 없는 결과도 알린다. 비어 있는 자리가 직렬화를 깨뜨리면 안 된다. */
    @Test
    void carriesAnEventThatHasNoInterpretation() throws Exception {
        BlockingQueue<InterpretationEvent> received = new ArrayBlockingQueue<>(4);
        subscriber.subscribe(received::add);
        waitForSubscription();

        InterpretationEvent sent = new InterpretationEvent(
                InterpretationEventType.INTERPRETATION_COMPLETED, UUID.randomUUID(), UUID.randomUUID(), null);
        publisher.publish(sent);

        assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(sent);
    }

    /** 등록은 비동기다. 구독이 서기 전에 발행하면 pub/sub 특성상 그 사건은 사라진다. */
    private void waitForSubscription() throws InterruptedException {
        for (int attempt = 0; attempt < 50 && !listeners.isRunning(); attempt++) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        TimeUnit.MILLISECONDS.sleep(200);
    }
}
