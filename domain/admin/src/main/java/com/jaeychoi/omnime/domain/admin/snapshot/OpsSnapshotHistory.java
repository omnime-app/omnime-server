package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 스냅샷의 납작한 값({@link OpsSnapshot#gauges()})을 쌓아 둔 작은 표. 추세는 큐 표를 기간으로 다시 훑지 않고 여기서만 그린다. */
public interface OpsSnapshotHistory {

    void append(Instant capturedAt, Map<String, Long> gauges);

    /** {@code before}보다 이른 기록을 지우고 지운 수를 돌려준다. */
    int purgeBefore(Instant before);

    /** {@code [from, to)}를 {@code bucket} 간격으로 나눠 칸마다 값 이름별 최댓값. 기록이 없는 칸은 빠진다. 시작 차례. */
    List<OpsTrend.TrendBucket> peaks(Instant from, Instant to, Duration bucket);
}
