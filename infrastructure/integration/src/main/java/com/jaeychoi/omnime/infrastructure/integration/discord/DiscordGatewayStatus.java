package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamPhase;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamState;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamStatus;

/**
 * {@link DiscordGatewayClient}가 적고 운영 상태판이 읽는 연결 상태. 값을 메모리에만 들고 있다 — 클라이언트의 스레드가 DB를 기다리지 않게, 표에 쓰는 일은
 * 읽는 쪽이 30초마다 한다.
 *
 * <p>칸마다 {@code volatile}이라 읽는 쪽이 칸 사이에서 조금 어긋난 값을 볼 수 있다. 상태판 한 줄이라 그 정도는 괜찮다.
 */
final class DiscordGatewayStatus implements InboundStreamStatus {

    private final Clock clock;

    private volatile InboundStreamPhase phase = InboundStreamPhase.IDLE;
    private volatile Instant startedAt;
    private volatile Instant lastReadyAt;
    private volatile Instant lastResumedAt;
    private volatile Instant lastAcknowledgedAt;
    private volatile int reconnects;

    DiscordGatewayStatus(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String providerKey() {
        return DiscordInboundEventGateway.PROVIDER_KEY;
    }

    @Override
    public InboundStreamState current() {
        return new InboundStreamState(
                phase,
                Optional.ofNullable(startedAt),
                Optional.ofNullable(lastReadyAt),
                Optional.ofNullable(lastResumedAt),
                Optional.ofNullable(lastAcknowledgedAt),
                reconnects);
    }

    void connecting() {
        if (startedAt == null) {
            startedAt = clock.instant();
        }
        phase = InboundStreamPhase.CONNECTING;
    }

    void ready() {
        lastReadyAt = clock.instant();
        phase = InboundStreamPhase.CONNECTED;
    }

    void resumed() {
        lastResumedAt = clock.instant();
        phase = InboundStreamPhase.CONNECTED;
    }

    void acknowledged() {
        lastAcknowledgedAt = clock.instant();
    }

    /** 스케줄러 스레드에서만 부른다 — 횟수 올리기가 한 스레드라 원자적일 필요가 없다. */
    void reconnecting() {
        reconnects++;
        phase = InboundStreamPhase.RECONNECTING;
    }

    void abandoned() {
        phase = InboundStreamPhase.ABANDONED;
    }

    void stopped() {
        phase = InboundStreamPhase.STOPPED;
    }
}
