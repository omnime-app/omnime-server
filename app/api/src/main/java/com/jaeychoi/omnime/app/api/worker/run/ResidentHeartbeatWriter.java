package com.jaeychoi.omnime.app.api.worker.run;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamState;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamStatus;

import lombok.extern.slf4j.Slf4j;

/**
 * 상주 워커의 하트비트를 30초마다 워커 표에 덮어쓴다 — 루프 하나에 한 줄, 상시 연결 하나에 한 줄. 루프는 메모리만 고치고({@link ResidentLoops}),
 * 연결은 자기 상태를 메모리에 든다({@link InboundStreamStatus}). DB에 쓰는 것은 여기뿐이라 쓰기 횟수가 루프가 도는 횟수와 무관하다.
 *
 * <p><b>{@code @Scheduled}가 아니라 제 스레드에서 돈다.</b> 스케줄러는 스레드 하나를 정기 작업 전부가 나눠 쓴다 — 오래 걸리는 회차 하나가 그 스레드를
 * 쥐면 하트비트까지 밀려 멀쩡한 루프가 멈춘 것처럼 보인다.
 *
 * <p>쓰는 값의 {@code heartbeat_at}은 쓰는 시각이 아니라 루프가 마지막으로 돈 시각이다. 루프가 멈추면 이 값이 멈추고, 프로세스가 죽으면
 * {@code updated_at}까지 멈춘다 — 둘을 보면 어느 쪽인지 갈린다.
 */
@Slf4j
@Component
public class ResidentHeartbeatWriter implements SmartLifecycle {

    static final Duration INTERVAL = Duration.ofSeconds(30);

    /** 연결 줄의 워커 이름 앞머리. 뒤에 제공자 키가 붙는다({@code InboundStream.discord}). */
    static final String INBOUND_STREAM_PREFIX = "InboundStream.";

    private final WorkerRunRepository runs;
    private final List<InboundStreamStatus> streams;
    private final Clock clock = Clock.systemUTC();

    private volatile ScheduledExecutorService writer;

    public ResidentHeartbeatWriter(WorkerRunRepository runs, List<InboundStreamStatus> streams) {
        this.runs = runs;
        this.streams = List.copyOf(streams);
    }

    @Override
    public void start() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable ->
                Thread.ofPlatform().name("resident-heartbeat").daemon(true).unstarted(runnable));
        scheduler.scheduleWithFixedDelay(
                this::writeAll, INTERVAL.toMillis(), INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
        writer = scheduler;
    }

    @Override
    public void stop() {
        ScheduledExecutorService scheduler = writer;
        writer = null;
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    @Override
    public boolean isRunning() {
        return writer != null;
    }

    /** 줄마다 따로 쓴다. 한 줄이 실패해도 나머지는 쓴다 — 예외가 새면 스레드의 다음 회차가 사라진다. */
    void writeAll() {
        for (ResidentBeat beat : beats()) {
            try {
                runs.beat(beat, clock.instant());
            } catch (RuntimeException failure) {
                log.warn(
                        "resident heartbeat was not recorded for {}: {}",
                        beat.workerName(),
                        failure.getClass().getName());
            }
        }
    }

    List<ResidentBeat> beats() {
        List<ResidentBeat> beats = new ArrayList<>(ResidentLoops.snapshot());
        for (InboundStreamStatus stream : streams) {
            beats.add(beat(stream));
        }
        return beats;
    }

    static ResidentBeat beat(InboundStreamStatus stream) {
        InboundStreamState state = stream.current();
        return new ResidentBeat(
                INBOUND_STREAM_PREFIX + stream.providerKey(),
                state.startedAt(),
                state.lastAcknowledgedAt(),
                state.reconnects(),
                Optional.of(state.phase().name()),
                state.lastReadyAt(),
                state.lastResumedAt());
    }

    /** 이 프로세스의 상시 연결 줄 이름들. 기록 전에도 표에 줄이 서게. */
    List<String> streamNames() {
        return streams.stream()
                .map(stream -> INBOUND_STREAM_PREFIX + stream.providerKey())
                .toList();
    }
}
