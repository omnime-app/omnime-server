package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import lombok.extern.slf4j.Slf4j;

/**
 * 스냅샷 한 장을 만들어(Redis·DB·프로세스 지표) 마지막 값으로 두고, 추세 표에 한 줄 쌓고, 보관 기간(7일)이 지난 줄을 지운다. 잠금은 부르는 쪽(워커)이 잡는다.
 *
 * <p><b>원천 하나가 실패해도 나머지는 남긴다.</b> Redis가 죽었을 때야말로 DB 쪽 값이 필요하다. 못 읽은 쪽은 비워 둔다({@link OpsSnapshot}).
 * 마지막 값 저장·추세 쌓기·지우기도 서로 막지 않는다.
 */
@Slf4j
public final class CollectOpsSnapshot {

    private final OpsRedisReadings redisReadings;
    private final OpsQueueReadings queueReadings;
    private final OpsProcessReadings processReadings;
    private final OpsSnapshotStore store;
    private final OpsSnapshotHistory history;
    private final Clock clock;
    private final Duration retention;
    private final Duration interpretationStuckAfter;
    private final Duration marketingClaimTimeout;

    public CollectOpsSnapshot(
            OpsRedisReadings redisReadings,
            OpsQueueReadings queueReadings,
            OpsProcessReadings processReadings,
            OpsSnapshotStore store,
            OpsSnapshotHistory history,
            Clock clock,
            Duration retention,
            Duration interpretationStuckAfter,
            Duration marketingClaimTimeout) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("ops snapshot retention must be positive: " + retention);
        }
        this.redisReadings = redisReadings;
        this.queueReadings = queueReadings;
        this.processReadings = processReadings;
        this.store = store;
        this.history = history;
        this.clock = clock;
        this.retention = retention;
        this.interpretationStuckAfter = interpretationStuckAfter;
        this.marketingClaimTimeout = marketingClaimTimeout;
    }

    public OpsSnapshot collect() {
        Instant now = clock.instant();
        OpsSnapshot.RedisReadings redis = null;
        try {
            redis = redisReadings.read(now);
        } catch (RuntimeException failure) {
            log.warn("ops snapshot could not read redis: {}", failure.toString());
        }
        OpsSnapshot.DatabaseReadings database = null;
        try {
            database = queueReadings.read(new OpsQueueReadings.Cutoffs(
                    now, now.minus(interpretationStuckAfter), now.minus(marketingClaimTimeout)));
        } catch (RuntimeException failure) {
            log.warn("ops snapshot could not read the database: {}", failure.toString());
        }
        OpsSnapshot.ProcessReadings process = null;
        try {
            process = processReadings.read();
        } catch (RuntimeException failure) {
            log.warn("ops snapshot could not read process metrics: {}", failure.toString());
        }
        OpsSnapshot snapshot = new OpsSnapshot(now, redis, database, process);

        try {
            store.putLatest(snapshot);
        } catch (RuntimeException failure) {
            log.warn("ops snapshot was not stored: {}", failure.toString());
        }
        try {
            history.append(now, snapshot.gauges());
            history.purgeBefore(now.minus(retention));
        } catch (RuntimeException failure) {
            log.warn("ops snapshot history was not written: {}", failure.toString());
        }
        return snapshot;
    }
}
