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
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.ResidentLoops;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.SweepInterpretationJobs;

import lombok.extern.slf4j.Slf4j;

/**
 * 해석 잡을 실제로 돌리는 워커. 큐를 계속 비우는 루프 하나와 잃어버린 잡을 되찾는 스윕 하나로 되어
 * 있다.
 *
 * <p><b>이 클래스가 워커 프로세스의 전부다.</b> 워커를 따로 띄우게 되면 이 클래스와 부트 메인만 새
 * 모듈로 옮기면 된다 — 도메인 유스케이스와 어댑터는 이미 프로세스에 매여 있지 않고, 결과를 앱까지
 * 보내는 경로도 이미 Redis를 지난다. 그때 API 쪽 워커는 {@code omnime.worker.enabled=false}로 끈다.
 *
 * <p>{@code @EnableScheduling}이 여기 붙는 이유는 이 저장소에서 주기 실행을 하는 것이 스윕뿐이고,
 * 워커를 끄면 스윕도 함께 꺼져야 하기 때문이다.
 *
 * <p><b>부팅 복구를 따로 만들지 않는다.</b> 스윕이 곧 부팅 복구다 — 이 서버는 간헐적으로 뜨고, 뜬
 * 직후의 상태는 "오래 그대로 남아 있는 잡이 많은 상태"와 정확히 같다.
 */
@Slf4j
@Component
@EnableScheduling
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class InterpretationWorker implements SmartLifecycle {

    /** 워커 표의 상주 워커 이름. 루프가 돌 때마다 메모리 한 칸을 고치고, 표에는 30초마다 한 번 쓴다({@link ResidentLoops}). */
    static final String LOOP_NAME = "InterpretationWorker.loop";

    /** 큐나 DB가 잠깐 죽었을 때 루프가 초당 수천 번 도는 것을 막는다. */
    private static final Duration FAILURE_BACKOFF = Duration.ofSeconds(1);

    private final InterpretationJobQueue queue;
    private final RunInterpretationJob runInterpretationJob;
    private final SweepInterpretationJobs sweepInterpretationJobs;
    private final Duration pollTimeout;
    private final Duration shutdownTimeout;
    private final ExecutorService loop = Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("interpretation-worker").unstarted(runnable));
    /**
     * 잡 하나는 가벼운 스레드 하나에서 돈다. 에이전트는 요청 하나에 모델을 여러 번 불러 몇 초씩 걸리고, 그 시간 대부분은 제공자의
     * 답을 기다리는 시간이다 — 한 스레드로 차례로 돌리면 A가 끝날 때까지 B가 기다린다.
     */
    private final ExecutorService jobs = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("interpretation-job-", 0).factory());
    /**
     * 동시에 도는 잡의 수. <b>자리가 날 때만 큐에서 꺼낸다</b> — 먼저 꺼내 두고 기다리게 하면 그 잡은 RUNNING도 아닌 채 이
     * 프로세스에만 있어, 죽으면 스윕이 되찾기 전까지 사라진다. 한 사람의 대화 요청은 지금처럼 앞 요청이 끝나야 대기열에 오르므로
     * (PromoteWaitingBundle) 동시에 도는 것은 서로 다른 사람의 요청이다.
     */
    private final Semaphore slots;

    private final int concurrency;

    private volatile boolean running;

    public InterpretationWorker(
            InterpretationJobQueue queue,
            RunInterpretationJob runInterpretationJob,
            SweepInterpretationJobs sweepInterpretationJobs,
            @Value("${omnime.worker.poll-timeout}") Duration pollTimeout,
            @Value("${omnime.worker.shutdown-timeout}") Duration shutdownTimeout,
            @Value("${omnime.worker.concurrency}") int concurrency) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("worker concurrency must be positive");
        }
        this.concurrency = concurrency;
        this.slots = new Semaphore(concurrency);
        this.queue = queue;
        this.runInterpretationJob = runInterpretationJob;
        this.sweepInterpretationJobs = sweepInterpretationJobs;
        this.pollTimeout = pollTimeout;
        this.shutdownTimeout = shutdownTimeout;
    }

    @Override
    public void start() {
        running = true;
        ResidentLoops.started(LOOP_NAME);
        submitLoop();
        log.info("interpretation worker started");
    }

    /**
     * **돌고 있는 것 하나가 끝나기를 기다린 뒤 멈춘다.**
     *
     * <p>중간에 끊으면 그 잡은 {@code RUNNING}인 채 남고, 스윕이 되살려 <b>같은 입력으로 AI를 한 번 더
     * 부른다</b> — 사용자는 그만큼 더 기다리고 비용은 두 번 나간다. 배포는 이 서버에서 가장 자주
     * 일어나는 "멈춤"이라, 배포할 때마다 그 일이 생기는 셈이었다.
     *
     * <p>{@code running}을 내리면 루프는 다음을 집지 않고 빠져나오고(큐에서 대기 중이었다면 poll 타임아웃 안에), 돌고 있는 잡들은
     * 끝날 때까지 기다린다. 둘을 합쳐 {@code shutdown-timeout} 안이다.
     */
    @Override
    public void stop() {
        running = false;
        loop.shutdown();
        jobs.shutdown();
        try {
            long deadline = System.nanoTime() + shutdownTimeout.toNanos();
            if (!loop.awaitTermination(shutdownTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                loop.shutdownNow();
            }
            long left = Math.max(0, deadline - System.nanoTime());
            if (!jobs.awaitTermination(left, TimeUnit.NANOSECONDS)) {
                log.warn("interpretation jobs did not finish within {}, interrupting", shutdownTimeout);
                jobs.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            loop.shutdownNow();
            jobs.shutdownNow();
        }
        log.info("interpretation worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * 잃어버린 잡을 되찾는다. 큐에서 사라진 잡과 죽은 워커가 쥔 잡이 모두 여기서 되살아난다.
     *
     * <p>워커가 여러 대여도 이 메서드가 겹쳐 도는 것은 안전하다 — 되살리기는 조건부 UPDATE이고,
     * 다시 실린 잡을 실제로 집는 것은 선점 하나뿐이다.
     */
    @Scheduled(fixedDelayString = "${omnime.worker.sweep-interval}")
    void recoverLostJobs() {
        try {
            int requeued = sweepInterpretationJobs.sweep();
            WorkerRun.processed(requeued);
            if (requeued > 0) {
                log.info("interpretation sweep requeued {} job(s)", requeued);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("interpretation sweep failed: {}", failure.toString());
        }
    }

    private void drainQueue() {
        while (running) {
            ResidentLoops.beat(LOOP_NAME);
            boolean holding = false;
            try {
                slots.acquire();
                holding = true;
                Optional<UUID> jobId = queue.poll(pollTimeout);
                if (jobId.isPresent()) {
                    jobs.execute(() -> runAndRelease(jobId.get()));
                    holding = false;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                running = false;
            } catch (Throwable failure) {
                // RuntimeException만 잡으면 Error 하나에 루프가 통째로 죽는다. 임베딩 런타임처럼
                // 네이티브를 타는 부품은 Error를 던질 수 있고, 그때 이 루프가 조용히 사라졌다.
                log.error("interpretation worker loop failed: {}", failure.toString(), failure);
                if (failure instanceof VirtualMachineError fatal) {
                    // 힙이나 스택이 무너진 상태에서 더 도는 것은 의미가 없다. 여기서만 멈춘다.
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

    /** 잡 하나. 잡은 실패를 스스로 적고 끝나지만, 그 밖의 것이 새어도 자리는 돌려준다. */
    private void runAndRelease(UUID jobId) {
        try {
            runInterpretationJob.run(jobId);
        } catch (VirtualMachineError fatal) {
            running = false;
            throw fatal;
        } catch (Throwable failure) {
            log.error("interpretation job {} failed outside the job: {}", jobId, failure.toString(), failure);
        } finally {
            slots.release();
            ResidentLoops.beat(LOOP_NAME);
        }
    }

    /** 지금 돌고 있는 잡 수. 시험과 진단이 본다. */
    int busySlots() {
        return concurrency - slots.availablePermits();
    }

    /**
     * 루프가 어떤 이유로든 빠져나오면 다시 올린다.
     *
     * <p><b>스레드는 살아 있는데 아무도 큐를 꺼내지 않는 상태가 가장 나쁘다.</b> 겉으로는 멀쩡하고
     * 헬스체크도 통과하는데 잡만 조용히 쌓인다 — 실제로 그렇게 몇 시간을 흘려보냈다.
     * {@code submit}이 돌려주는 Future는 아무도 읽지 않으므로 루프가 죽어도 예외가 어디에도 남지
     * 않는다. 그래서 끝나는 자리를 직접 잡는다.
     */
    private void submitLoop() {
        loop.submit(() -> {
            try {
                drainQueue();
            } finally {
                if (running) {
                    log.error("interpretation worker loop exited while running, restarting");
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
