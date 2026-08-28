package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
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

import com.jaeychoi.omnime.domain.user.RefreshToken;
import com.jaeychoi.omnime.domain.user.RefreshTokenRecord;

/** 재사용 감지는 markUsed의 원자성에 달려 있다. 인메모리 페이크로는 검증되지 않으므로 실제 Redis로 돌린다. */
class RedisRefreshTokenStoreTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private RedisRefreshTokenStore store;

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
        store = new RedisRefreshTokenStore(redis, Duration.ofMinutes(30), Clock.systemUTC());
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
    void storesAndFindsTheIssuedToken() {
        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        RefreshToken token = store.issue(userId, familyId);
        RefreshTokenRecord found = store.find(token.value()).orElseThrow();

        assertThat(found.userId()).isEqualTo(userId);
        assertThat(found.familyId()).isEqualTo(familyId);
        assertThat(found.used()).isFalse();
    }

    @Test
    void markUsedSucceedsOnceAndFailsAfterwards() {
        RefreshToken token = store.issue(UUID.randomUUID(), UUID.randomUUID());

        assertThat(store.markUsed(token.value())).isTrue();
        assertThat(store.markUsed(token.value())).isFalse();
    }

    @Test
    void exactlyOneOfManyConcurrentMarkUsedCallsWins() throws Exception {
        RefreshToken token = store.issue(UUID.randomUUID(), UUID.randomUUID());

        int threads = 16;
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<Boolean>> attempts = java.util.stream.IntStream.range(0, threads)
                    .<Callable<Boolean>>mapToObj(i -> () -> store.markUsed(token.value()))
                    .toList();

            long winners = pool.invokeAll(attempts).stream()
                    .map(RedisRefreshTokenStoreTest::get)
                    .filter(Boolean::booleanValue)
                    .count();

            assertThat(winners).as("동시 요청 중 한 쪽만 회전 권리를 가져야 한다").isEqualTo(1);
        }
    }

    @Test
    void revokingAFamilyDeletesEveryTokenItIssued() {
        UUID familyId = UUID.randomUUID();
        RefreshToken first = store.issue(UUID.randomUUID(), familyId);
        RefreshToken second = store.issue(UUID.randomUUID(), familyId);
        RefreshToken other = store.issue(UUID.randomUUID(), UUID.randomUUID());

        store.revokeFamily(familyId);

        assertThat(store.find(first.value())).isEmpty();
        assertThat(store.find(second.value())).isEmpty();
        assertThat(store.find(other.value())).as("다른 계열은 살아 있어야 한다").isPresent();
    }

    @Test
    void revokingAllForAUserDeletesEveryFamilyTheyHaveButLeavesOtherUsersAlone() {
        UUID userId = UUID.randomUUID();
        RefreshToken firstFamily = store.issue(userId, UUID.randomUUID());
        RefreshToken secondFamily = store.issue(userId, UUID.randomUUID());
        RefreshToken otherUser = store.issue(UUID.randomUUID(), UUID.randomUUID());

        store.revokeAllForUser(userId);

        assertThat(store.find(firstFamily.value())).as("사용자의 첫 번째 계열은 폐기돼야 한다").isEmpty();
        assertThat(store.find(secondFamily.value())).as("사용자의 두 번째 계열도 폐기돼야 한다").isEmpty();
        assertThat(store.find(otherUser.value())).as("다른 사용자의 계열은 살아 있어야 한다").isPresent();
    }

    private static Boolean get(Future<Boolean> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
