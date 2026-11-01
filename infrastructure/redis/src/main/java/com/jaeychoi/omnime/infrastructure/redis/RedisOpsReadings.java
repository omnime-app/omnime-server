package com.jaeychoi.omnime.infrastructure.redis;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.jaeychoi.omnime.domain.admin.snapshot.OpsRedisReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;

import io.lettuce.core.cluster.api.async.RedisClusterAsyncCommands;

/**
 * 상태판의 Redis 값. 연결 하나에서 차례로 부르고, 명령은 다섯 가지뿐이다 — {@code LLEN}·{@code ZCARD}·{@code ZCOUNT}(O(1)·O(log N)),
 * {@code PUBSUB NUMSUB}(채널 하나), {@code PTTL}(잠금 키마다). 무엇을 부르는지는 {@code RedisOpsReadingsTest}가 서버의 명령 통계로 고정한다.
 *
 * <p>키 이름은 그 키를 쓰는 어댑터의 상수를 그대로 가져온다. 한쪽에서 이름을 바꾸면 여기도 따라온다.
 */
final class RedisOpsReadings implements OpsRedisReadings {

    /** 정기 작업 잠금 — 상태판의 이름 → 키. 수집기 자기 잠금도 든다. */
    static final Map<String, String> WORKER_LOCKS;

    private static final List<String> ORDERED_LOCKS;

    static {
        Map<String, String> locks = new LinkedHashMap<>();
        locks.put("integration-token-touch", RedisIntegrationTokenTouchLock.KEY);
        locks.put("integration-disconnect", RedisIntegrationDisconnectLock.KEY);
        locks.put("withdrawn-user-cleanup", RedisWithdrawnUserCleanupLock.KEY);
        locks.put("team-lifecycle", RedisTeamLifecycleLock.KEY);
        locks.put("team-schedule-requests", RedisTeamScheduleRequestLock.KEY);
        locks.put("team-time-polls", RedisTeamTimePollLock.KEY);
        locks.put("roster-requests", RedisRosterRequestLock.KEY);
        locks.put("shift-overtime-asks", RedisShiftOvertimeAskLock.KEY);
        locks.put("ops-snapshot", RedisOpsSnapshotLock.KEY);
        WORKER_LOCKS = Map.copyOf(locks);
        ORDERED_LOCKS = List.copyOf(locks.keySet());
    }

    private final StringRedisTemplate redis;
    private final String eventsChannel;
    private final Duration bundleClaimLease;

    RedisOpsReadings(StringRedisTemplate redis, String eventsChannel, Duration bundleClaimLease) {
        this.redis = redis;
        this.eventsChannel = eventsChannel;
        this.bundleClaimLease = bundleClaimLease;
    }

    @Override
    public OpsSnapshot.RedisReadings read(Instant now) {
        return redis.execute((RedisCallback<OpsSnapshot.RedisReadings>) connection -> read(connection, now));
    }

    private OpsSnapshot.RedisReadings read(RedisConnection connection, Instant now) {
        double nowMillis = now.toEpochMilli();
        double stalledBefore = now.minus(bundleClaimLease).toEpochMilli();
        List<OpsSnapshot.WorkerLock> locks = new ArrayList<>();
        for (String name : ORDERED_LOCKS) {
            locks.add(OpsSnapshot.WorkerLock.fromPttl(
                    name, orZero(connection.keyCommands().pTtl(bytes(WORKER_LOCKS.get(name))))));
        }
        return new OpsSnapshot.RedisReadings(
                orZero(connection.listCommands().lLen(bytes(RedisInterpretationJobQueue.KEY))),
                orZero(connection.listCommands().lLen(bytes(RedisMessageScreeningQueue.KEY))),
                orZero(connection.listCommands().lLen(bytes(RedisRosterSolveQueue.KEY))),
                orZero(connection.zSetCommands().zCard(bytes(RedisRoomBundleBin.DUE))),
                orZero(connection
                        .zSetCommands()
                        .zCount(bytes(RedisRoomBundleBin.DUE), Double.NEGATIVE_INFINITY, nowMillis)),
                orZero(connection.zSetCommands().zCard(bytes(RedisRoomBundleBin.CLAIMS))),
                orZero(connection
                        .zSetCommands()
                        .zCount(bytes(RedisRoomBundleBin.CLAIMS), Double.NEGATIVE_INFINITY, stalledBefore)),
                subscribers(connection),
                locks);
    }

    /**
     * {@code PUBSUB NUMSUB <채널>}. Spring Data Redis에 이 명령의 자리가 없고, 날 명령으로 보내면 Lettuce가 답(배열 속 정수)을 바이트로만 읽으려다
     * 실패한다. 그래서 Lettuce 연결의 명령을 그대로 부른다. 다른 드라이버면 세지 않는다(0이 아니라 -1).
     */
    private long subscribers(RedisConnection connection) {
        if (!(connection.getNativeConnection() instanceof RedisClusterAsyncCommands<?, ?> lettuce)) {
            return -1L;
        }
        @SuppressWarnings("unchecked")
        RedisClusterAsyncCommands<byte[], byte[]> commands = (RedisClusterAsyncCommands<byte[], byte[]>) lettuce;
        byte[] channel = bytes(eventsChannel);
        try {
            Map<byte[], Long> counts = commands.pubsubNumsub(channel).get(2, TimeUnit.SECONDS);
            return counts.values().stream().mapToLong(Long::longValue).sum();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while reading pubsub subscribers", interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("pubsub subscribers could not be read", failure);
        }
    }

    private static long orZero(Long value) {
        return value == null ? 0L : value;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
