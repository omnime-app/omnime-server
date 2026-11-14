package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;

/**
 * 상태판 수집이 Redis에 보내는 명령을 <b>서버의 명령 통계</b>({@code INFO commandstats})로 고정한다. 어댑터 코드를 고쳐 {@code KEYS}·{@code SCAN}
 * 같은 순회가 끼어들면 이 시험이 깨진다 — 래퍼가 아니라 실제로 나간 명령을 본다.
 */
class RedisOpsReadingsTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");
    private static final String CHANNEL = "omnime:interpretation:events";

    /** 수집 한 회차(잠금 잡기 → 읽기 → 마지막 값 쓰기)와 콘솔 읽기가 쓰는 명령 전부. */
    private static final Set<String> ALLOWED = Set.of("llen", "zcard", "zcount", "pubsub|numsub", "pttl", "set", "get");

    private static final Set<String> FORBIDDEN = Set.of(
            "keys",
            "scan",
            "sscan",
            "hscan",
            "zscan",
            "smembers",
            "hgetall",
            "hkeys",
            "hvals",
            "lrange",
            "xrange",
            "xrevrange",
            "zrange",
            "zrangebyscore",
            "sort",
            "dump");

    private static LettuceConnectionFactory connectionFactory;

    private StringRedisTemplate redis;
    private final ObjectMapper objectMapper = JsonMapper.builder()
            .findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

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

    @Test
    void sendsOnlyCheapCommands() {
        redis.opsForList().leftPush(RedisInterpretationJobQueue.KEY, "job");
        redis.opsForZSet()
                .add(RedisRoomBundleBin.DUE, "room", NOW.minusSeconds(5).toEpochMilli());
        redis.opsForValue().set(RedisWithdrawnUserCleanupLock.KEY, "token", Duration.ofMinutes(1));
        resetCommandStats();

        new RedisOpsSnapshotLock(redis).tryAcquire(Duration.ofSeconds(28));
        OpsSnapshot.RedisReadings readings = new RedisOpsReadings(redis, CHANNEL, Duration.ofMinutes(5)).read(NOW);
        RedisOpsSnapshotStore store = new RedisOpsSnapshotStore(redis, objectMapper, Duration.ofSeconds(75));
        store.putLatest(new OpsSnapshot(NOW, readings, null, null));
        store.latest();

        Set<String> sent = sentCommands();
        assertThat(sent).as("보낸 명령").isEqualTo(ALLOWED);
        assertThat(sent).as("순회·통째 읽기 명령").doesNotContainAnyElementsOf(FORBIDDEN);
    }

    @Test
    void readsQueueLengthsBundlesAndLocks() {
        redis.opsForList().leftPush(RedisInterpretationJobQueue.KEY, "a");
        redis.opsForList().leftPush(RedisInterpretationJobQueue.KEY, "b");
        redis.opsForList().leftPush(RedisMessageScreeningQueue.KEY, "c");
        redis.opsForZSet()
                .add(RedisRoomBundleBin.DUE, "past", NOW.minusSeconds(5).toEpochMilli());
        redis.opsForZSet()
                .add(RedisRoomBundleBin.DUE, "future", NOW.plusSeconds(60).toEpochMilli());
        redis.opsForZSet()
                .add(
                        RedisRoomBundleBin.CLAIMS,
                        "old",
                        NOW.minus(Duration.ofMinutes(6)).toEpochMilli());
        redis.opsForZSet()
                .add(RedisRoomBundleBin.CLAIMS, "fresh", NOW.minusSeconds(10).toEpochMilli());
        redis.opsForValue().set(RedisWithdrawnUserCleanupLock.KEY, "token", Duration.ofMinutes(1));

        OpsSnapshot.RedisReadings readings = new RedisOpsReadings(redis, CHANNEL, Duration.ofMinutes(5)).read(NOW);

        assertThat(readings.interpretationJobs()).isEqualTo(2);
        assertThat(readings.screening()).isEqualTo(1);
        assertThat(readings.rosterSolveRuns()).isZero();
        assertThat(readings.bundlesDue()).isEqualTo(2);
        assertThat(readings.bundlesOverdue()).isEqualTo(1);
        assertThat(readings.bundlesClaimed()).isEqualTo(2);
        assertThat(readings.bundlesClaimStalled()).isEqualTo(1);
        assertThat(readings.eventSubscribers()).isZero();
        assertThat(readings.workerLocks()).hasSize(RedisOpsReadings.WORKER_LOCKS.size());
        assertThat(readings.workerLocks())
                .filteredOn(OpsSnapshot.WorkerLock::held)
                .extracting(OpsSnapshot.WorkerLock::name)
                .containsExactly("withdrawn-user-cleanup");
    }

    @Test
    void keepsTheLatestSnapshotForAShortWhile() {
        RedisOpsSnapshotStore store = new RedisOpsSnapshotStore(redis, objectMapper, Duration.ofSeconds(75));
        OpsSnapshot snapshot = new OpsSnapshot(
                NOW,
                new OpsSnapshot.RedisReadings(
                        1, 2, 3, 4, 5, 6, 7, 8, List.of(new OpsSnapshot.WorkerLock("x", true, 10L))),
                null,
                new OpsSnapshot.ProcessReadings(1L, 2L, null, null, 0.25, 40L, 1L, 9L, 0L));

        store.putLatest(snapshot);

        assertThat(store.latest()).contains(snapshot);
        assertThat(redis.getExpire(RedisOpsSnapshotStore.KEY)).isBetween(1L, 75L);
    }

    @Test
    void holdsTheCollectionPassWithoutReleasingIt() {
        RedisOpsSnapshotLock lock = new RedisOpsSnapshotLock(redis);

        assertThat(lock.tryAcquire(Duration.ofSeconds(28))).isPresent();
        assertThat(lock.tryAcquire(Duration.ofSeconds(28))).as("같은 창 안의 다른 대").isEmpty();
    }

    private void resetCommandStats() {
        redis.execute(
                connection -> {
                    connection.serverCommands().resetConfigStats();
                    return null;
                },
                true);
    }

    /** {@code cmdstat_<명령>:calls=…} 줄에서 명령 이름만. 통계를 읽는 INFO와 지우는 CONFIG는 뺀다. */
    private Set<String> sentCommands() {
        var info = redis.execute(connection -> connection.serverCommands().info("commandstats"), true);
        Set<String> names = new TreeSet<>();
        for (String key : info.stringPropertyNames()) {
            String name = key.startsWith("cmdstat_") ? key.substring("cmdstat_".length()) : key;
            if (!name.equals("info") && !name.startsWith("config")) {
                names.add(name);
            }
        }
        return names;
    }
}
