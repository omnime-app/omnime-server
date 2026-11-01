package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 상주 워커 하나의 지금 모습. 30초마다 한 번 덮어쓴다.
 *
 * @param startedAt 이 프로세스에서 루프를 처음 올린 때
 * @param heartbeatAt 루프가 마지막으로 돈 때. 루프가 멈추면 이 값이 멈춘다 — 쓰는 시각이 아니다
 * @param restartCount 이 프로세스에서 루프가 죽어 다시 올린 횟수(상시 연결이면 다시 붙은 횟수)
 * @param connectionState 상시 연결만 — {@code CONNECTED}·{@code RECONNECTING} 같은 상태
 */
public record ResidentBeat(
        String workerName,
        Optional<Instant> startedAt,
        Optional<Instant> heartbeatAt,
        int restartCount,
        Optional<String> connectionState,
        Optional<Instant> lastReadyAt,
        Optional<Instant> lastResumedAt) {

    public ResidentBeat {
        Objects.requireNonNull(workerName, "workerName");
        startedAt = startedAt == null ? Optional.empty() : startedAt;
        heartbeatAt = heartbeatAt == null ? Optional.empty() : heartbeatAt;
        connectionState = connectionState == null ? Optional.empty() : connectionState;
        lastReadyAt = lastReadyAt == null ? Optional.empty() : lastReadyAt;
        lastResumedAt = lastResumedAt == null ? Optional.empty() : lastResumedAt;
    }

    /** 루프 하나 — 연결 상태가 없다. */
    public static ResidentBeat loop(String workerName, Instant startedAt, Instant heartbeatAt, int restartCount) {
        return new ResidentBeat(
                workerName,
                Optional.ofNullable(startedAt),
                Optional.ofNullable(heartbeatAt),
                restartCount,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }
}
