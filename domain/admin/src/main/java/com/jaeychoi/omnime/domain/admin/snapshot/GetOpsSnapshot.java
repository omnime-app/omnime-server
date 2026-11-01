package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * 마지막 스냅샷을 돌려준다. <b>인스턴스마다 잠깐 들고 있다가</b>({@code reuseFor}, 기본 10초) 내준다 — 관리자 열 명이 새로 고쳐도 Redis에는 인스턴스당
 * 10초에 한 번 {@code GET}이다. 수집 주기(30초)보다 짧아 값이 한 주기 넘게 늦지 않는다.
 */
public final class GetOpsSnapshot {

    private final OpsSnapshotStore store;
    private final Clock clock;
    private final Duration reuseFor;

    private volatile Cached cached;

    public GetOpsSnapshot(OpsSnapshotStore store, Clock clock, Duration reuseFor) {
        this.store = store;
        this.clock = clock;
        this.reuseFor = reuseFor;
    }

    public Optional<OpsSnapshot> latest() {
        Instant now = clock.instant();
        Cached current = cached;
        if (current != null && now.isBefore(current.readAt().plus(reuseFor))) {
            return current.snapshot();
        }
        Optional<OpsSnapshot> fresh = store.latest();
        cached = new Cached(now, fresh);
        return fresh;
    }

    private record Cached(Instant readAt, Optional<OpsSnapshot> snapshot) {}
}
