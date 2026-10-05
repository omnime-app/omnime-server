package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequest;

/** 1회성은 GETDEL의 원자성에 달려 있다. 인메모리 페이크로는 검증되지 않으므로 실제 Redis로 돌린다. */
class RedisAuthorizationRequestStoreTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisAuthorizationRequestStore store;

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
        store = new RedisAuthorizationRequestStore(redis, Duration.ofMinutes(10));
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
    void keepsTheUserAndProviderBoundToTheState() {
        UUID userId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plusSeconds(600);
        store.save(new AuthorizationRequest("state-1", userId, teamId, "webex", expiresAt));

        AuthorizationRequest found = store.consume("state-1").orElseThrow();

        assertThat(found.state()).isEqualTo("state-1");
        assertThat(found.userId()).isEqualTo(userId);
        assertThat(found.teamId()).as("콜백이 붙일 모임").isEqualTo(teamId);
        assertThat(found.providerKey()).isEqualTo("webex");
        assertThat(found.expiresAt().getEpochSecond()).isEqualTo(expiresAt.getEpochSecond());
    }

    @Test
    void consumesTheStateOnlyOnce() {
        store.save(new AuthorizationRequest(
                "state-1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                "webex",
                Instant.now().plusSeconds(600)));

        assertThat(store.consume("state-1")).isPresent();
        assertThat(store.consume("state-1")).isEmpty();
    }

    /** 같은 콜백이 동시에 두 번 들어와도 통과하는 쪽은 하나여야 한다. */
    @Test
    void lettingOnlyOneOfTwoConcurrentCallbacksThrough() throws Exception {
        store.save(new AuthorizationRequest(
                "race",
                UUID.randomUUID(),
                UUID.randomUUID(),
                "webex",
                Instant.now().plusSeconds(600)));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Optional<AuthorizationRequest>>> attempts =
                    List.of(() -> store.consume("race"), () -> store.consume("race"));
            long winners = pool.invokeAll(attempts).stream()
                    .map(RedisAuthorizationRequestStoreTest::get)
                    .filter(Optional::isPresent)
                    .count();

            assertThat(winners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void returnsNothingForAStateThatWasNeverIssued() {
        assertThat(store.consume("never-issued")).isEmpty();
        assertThat(store.consume(null)).isEmpty();
    }

    /** 콜백은 아무 문자열이나 들고 올 수 있다. 깨진 값은 예외가 아니라 조회 실패다. */
    @Test
    void treatsAMalformedValueAsAMiss() {
        redis.opsForValue().set("integration-auth:broken", "not-a-uuid:webex:123");

        assertThat(store.consume("broken")).isEmpty();
    }

    /** 모임에 붙이기 전의 값(필드 셋)은 붙일 모임을 몰라 쓰지 않는다. */
    @Test
    void treatsAValueWithoutATeamAsAMiss() {
        redis.opsForValue()
                .set(
                        "integration-auth:old",
                        UUID.randomUUID() + ":webex:"
                                + Instant.now().plusSeconds(600).getEpochSecond());

        assertThat(store.consume("old")).isEmpty();
    }

    /** TTL이 곧 만료 정책이다. 만료분을 훑어 지우는 청소 코드를 두지 않는다. */
    @Test
    void expiresTheStateWithTheConfiguredTtl() {
        store.save(new AuthorizationRequest(
                "state-1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                "webex",
                Instant.now().plusSeconds(600)));

        Long ttl = redis.getExpire("integration-auth:state-1");

        assertThat(ttl).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(600L);
    }

    private static <T> T get(Future<T> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
