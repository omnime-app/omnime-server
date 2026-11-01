package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * 지난 24시간을 15분 칸으로 — 추세 표({@link OpsSnapshotHistory})만 읽는다. 인스턴스마다 {@code reuseFor}(기본 1분) 동안 같은 답을 내준다. 칸이
 * 15분이라 1분 늦은 것은 보이지 않고, 관리자 수만큼 표를 다시 읽지 않는다.
 */
public final class GetOpsTrend {

    public static final Duration WINDOW = Duration.ofHours(24);
    public static final Duration BUCKET = Duration.ofMinutes(15);

    private final OpsSnapshotHistory history;
    private final Clock clock;
    private final Duration reuseFor;

    private volatile Cached cached;

    public GetOpsTrend(OpsSnapshotHistory history, Clock clock, Duration reuseFor) {
        this.history = history;
        this.clock = clock;
        this.reuseFor = reuseFor;
    }

    public OpsTrend last24Hours() {
        Instant now = clock.instant();
        Cached current = cached;
        if (current != null && now.isBefore(current.readAt().plus(reuseFor))) {
            return current.trend();
        }
        Instant to = now;
        Instant from = to.minus(WINDOW);
        OpsTrend trend = new OpsTrend(from, to, BUCKET, history.peaks(from, to, BUCKET));
        cached = new Cached(now, trend);
        return trend;
    }

    private record Cached(Instant readAt, OpsTrend trend) {}
}
