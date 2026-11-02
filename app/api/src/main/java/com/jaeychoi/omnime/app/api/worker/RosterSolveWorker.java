package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.RosterProperties;
import com.jaeychoi.omnime.app.api.worker.run.ResidentLoops;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.SweepRosterSolveRuns;

import lombok.extern.slf4j.Slf4j;

/**
 * 근무표 계산을 돌리는 워커(설계 5절 "잡 흐름" ③④⑤) — {@link InterpretationWorker}와 같은 뼈대: 큐를 비우는 루프 하나와 잃어버린 계산을 되찾는
 * 스윕 하나.
 *
 * <p><b>자리를 먼저 잡고 꺼낸다</b>({@code roster.solver.concurrency}, 처음 1). 꺼낸 뒤에 자리를 기다리면 다른 인스턴스가 쉬고 있어도 그 계산이 이
 * 인스턴스에 묶인다. 자리는 해석 잡과 따로다 — 풀이기는 CPU를 다 쓰므로 해석이 근무표 계산에 밀리지 않게. 계산 하나는 플랫폼 스레드 하나에서
 * 돈다(풀이기 스레드 1).
 *
 * <p>워커를 따로 띄우게 되면 이 클래스와 부트 메인만 새 모듈로 옮긴다 — 대기열이 Redis라 프로세스가 갈려도 그대로다(설계 "실행 자리").
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RosterSolveWorker implements SmartLifecycle {

    /** 워커 표의 상주 워커 이름. 루프가 돌 때마다 메모리 한 칸을 고치고, 표에는 30초마다 한 번 쓴다({@link ResidentLoops}). */
    static final String LOOP_NAME = "RosterSolveWorker.loop";

    private static final Duration FAILURE_BACKOFF = Duration.ofSeconds(1);

    private final RosterSolveQueue queue;
    private final RunRosterSolve runRosterSolve;
    private final SweepRosterSolveRuns sweepRosterSolveRuns;
    private final Duration pollTimeout;
    private final Duration shutdownTimeout;
    private final ExecutorService loop = Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("roster-solve-worker").unstarted(runnable));
    private final ExecutorService runs;
    private final Semaphore slots;
    private final int concurrency;

    private volatile boolean running;

    public RosterSolveWorker(
            RosterSolveQueue queue,
            RunRosterSolve runRosterSolve,
            SweepRosterSolveRuns sweepRosterSolveRuns,
            RosterProperties roster,
            @Value("${omnime.worker.poll-timeout}") Duration pollTimeout,
            @Value("${omnime.worker.shutdown-timeout}") Duration shutdownTimeout) {
        int concurrency = roster.solver().concurrency();
        if (concurrency < 1) {
            throw new IllegalArgumentException("roster solver concurrency must be positive");
        }
        this.concurrency = concurrency;
        this.slots = new Semaphore(concurrency);
        this.runs = Executors.newFixedThreadPool(
                concurrency, Thread.ofPlatform().name("roster-solve-", 0).factory());
        this.queue = queue;
        this.runRosterSolve = runRosterSolve;
        this.sweepRosterSolveRuns = sweepRosterSolveRuns;
        this.pollTimeout = pollTimeout;
        this.shutdownTimeout = shutdownTimeout;
    }

    @Override
    public void start() {
        running = true;
        ResidentLoops.started(LOOP_NAME);
        submitLoop();
        log.info("roster solve worker started with {} slot(s)", concurrency);
    }

    /**
     * 돌던 계산이 끝나기를 {@code shutdown-timeout}만큼 기다린 뒤 멈춘다. 끊긴 계산은 RUNNING으로 남고 임차가 지나면 스윕이 되살린다 — 계산은
     * AI 호출이 아니라 다시 돌려도 비용이 없다.
     */
    @Override
    public void stop() {
        running = false;
        loop.shutdown();
        runs.shutdown();
        try {
            long deadline = System.nanoTime() + shutdownTimeout.toNanos();
            if (!loop.awaitTermination(shutdownTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                loop.shutdownNow();
            }
            long left = Math.max(0, deadline - System.nanoTime());
            if (!runs.awaitTermination(left, TimeUnit.NANOSECONDS)) {
                log.warn("roster solve runs did not finish within {}, the sweep will recover them", shutdownTimeout);
                runs.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            loop.shutdownNow();
            runs.shutdownNow();
        }
        log.info("roster solve worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** 오래 대기인 계산을 다시 싣고, 임차가 지난 RUNNING을 되살린다. 여러 대가 겹쳐 돌아도 조건부 쓰기라 안전하다. */
    @Scheduled(fixedDelayString = "${roster.solver.sweep-interval}")
    void recoverLostRuns() {
        try {
            int requeued = sweepRosterSolveRuns.sweep();
            WorkerRun.processed(requeued);
            if (requeued > 0) {
                log.info("roster solve sweep requeued {} run(s)", requeued);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("roster solve sweep failed: {}", failure.toString());
        }
    }

    private void drainQueue() {
        while (running) {
            ResidentLoops.beat(LOOP_NAME);
            boolean holding = false;
            try {
                slots.acquire();
                holding = true;
                Optional<UUID> runId = queue.poll(pollTimeout);
                if (runId.isPresent()) {
                    runs.execute(() -> runAndRelease(runId.get()));
                    holding = false;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                running = false;
            } catch (Throwable failure) {
                log.error("roster solve worker loop failed: {}", failure.toString(), failure);
                if (failure instanceof VirtualMachineError fatal) {
                    running = false;
                    throw fatal;
                }
                backOff();
            } finally {
                if (holding) {
                    slots.release();
                }
            }
        }
    }

    private void runAndRelease(UUID runId) {
        try {
            runRosterSolve.run(runId);
        } catch (VirtualMachineError fatal) {
            running = false;
            throw fatal;
        } catch (Throwable failure) {
            log.error("roster solve run {} failed outside the run: {}", runId, failure.toString(), failure);
        } finally {
            slots.release();
            ResidentLoops.beat(LOOP_NAME);
        }
    }

    /** 지금 돌고 있는 계산 수. 시험과 진단이 본다. */
    int busySlots() {
        return concurrency - slots.availablePermits();
    }

    private void submitLoop() {
        loop.submit(() -> {
            try {
                drainQueue();
            } finally {
                if (running) {
                    log.error("roster solve worker loop exited while running, restarting");
                    ResidentLoops.restarted(LOOP_NAME);
                    backOff();
                    submitLoop();
                }
            }
        });
    }

    private void backOff() {
        try {
            TimeUnit.MILLISECONDS.sleep(FAILURE_BACKOFF.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }
}
