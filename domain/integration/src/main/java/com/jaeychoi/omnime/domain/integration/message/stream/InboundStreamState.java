package com.jaeychoi.omnime.domain.integration.message.stream;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 상시 연결의 지금 모습.
 *
 * @param startedAt 이 프로세스에서 처음 붙으려 한 때
 * @param lastAcknowledgedAt 상대가 우리 하트비트에 마지막으로 답한 때. 연결이 살아 있다는 가장 가까운 증거다
 * @param reconnects 이 프로세스에서 다시 붙으려 한 횟수
 */
public record InboundStreamState(
        InboundStreamPhase phase,
        Optional<Instant> startedAt,
        Optional<Instant> lastReadyAt,
        Optional<Instant> lastResumedAt,
        Optional<Instant> lastAcknowledgedAt,
        int reconnects) {

    public InboundStreamState {
        Objects.requireNonNull(phase, "phase");
        startedAt = startedAt == null ? Optional.empty() : startedAt;
        lastReadyAt = lastReadyAt == null ? Optional.empty() : lastReadyAt;
        lastResumedAt = lastResumedAt == null ? Optional.empty() : lastResumedAt;
        lastAcknowledgedAt = lastAcknowledgedAt == null ? Optional.empty() : lastAcknowledgedAt;
    }
}
