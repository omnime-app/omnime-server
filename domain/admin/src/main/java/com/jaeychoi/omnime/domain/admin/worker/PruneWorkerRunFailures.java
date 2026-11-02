package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Clock;
import java.time.Duration;

import lombok.RequiredArgsConstructor;

/** 실패 이력은 7일만 둔다. 지금 표는 워커마다 한 줄이라 지울 것이 없다. */
@RequiredArgsConstructor
public class PruneWorkerRunFailures {

    public static final Duration RETENTION = Duration.ofDays(7);

    private final WorkerRunRepository runs;
    private final Clock clock;

    /** 지운 줄 수. */
    public int prune() {
        return runs.deleteFailuresBefore(clock.instant().minus(RETENTION));
    }
}
