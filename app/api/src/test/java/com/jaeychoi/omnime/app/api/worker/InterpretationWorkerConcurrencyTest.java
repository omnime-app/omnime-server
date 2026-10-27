package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;

/** 잡이 서로 다른 스레드에서 함께 돌되 상한을 넘지 않는지, 자리가 날 때만 큐에서 꺼내는지, 멈출 때 돌던 잡을 기다리는지. */
class InterpretationWorkerConcurrencyTest {
    private final ConcurrentLinkedQueue<UUID> waiting = new ConcurrentLinkedQueue<>();
    private final AtomicInteger polled = new AtomicInteger();
    private final InterpretationJobQueue queue = new InterpretationJobQueue() {
        @Override
        public void enqueue(UUID jobId) {
            waiting.add(jobId);
        }

        @Override
        public Optional<UUID> poll(Duration timeout) {
            UUID next = waiting.poll();
            if (next != null) {
                polled.incrementAndGet();
                return Optional.of(next);
            }
            try {
                TimeUnit.MILLISECONDS.sleep(5);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return Optional.empty();
        }
    };

    /** 잡마다 문이 열릴 때까지 붙잡혀 있는 가짜. 그동안 몇 개가 함께 돌았는지 센다. */
    private static final class HeldJobs extends RunInterpretationJob {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger mostAtOnce = new AtomicInteger();
        final AtomicInteger finished = new AtomicInteger();
        final CountDownLatch gate = new CountDownLatch(1);

        HeldJobs() {
            super(
                    null, null, null, null, null, null, 1, null, null, null, null, null, null, null, null, null, null,
                    null, null, null);
        }

        @Override
        public void run(UUID jobId) {
            int now = running.incrementAndGet();
            mostAtOnce.accumulateAndGet(now, Math::max);
            try {
                gate.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                running.decrementAndGet();
                finished.incrementAndGet();
            }
        }
    }

    @Test
    void runsJobsTogetherUpToTheCapAndTakesOnlyWhatItCanRun() throws Exception {
        HeldJobs jobs = new HeldJobs();
        InterpretationWorker worker =
                new InterpretationWorker(queue, jobs, null, Duration.ofMillis(10), Duration.ofSeconds(5), 3);
        for (int i = 0; i < 7; i++) {
            queue.enqueue(UUID.randomUUID());
        }

        worker.start();
        waitUntil(() -> jobs.running.get() == 3);
        TimeUnit.MILLISECONDS.sleep(100);

        assertThat(jobs.mostAtOnce.get()).isEqualTo(3);
        assertThat(polled.get()).as("자리가 없으면 큐에서 꺼내지 않는다").isEqualTo(3);
        assertThat(worker.busySlots()).isEqualTo(3);

        jobs.gate.countDown();
        waitUntil(() -> jobs.finished.get() == 7);
        worker.stop();

        assertThat(jobs.mostAtOnce.get()).isLessThanOrEqualTo(3);
        assertThat(waiting).isEmpty();
    }

    @Test
    void stoppingWaitsForTheJobsInFlight() throws Exception {
        HeldJobs jobs = new HeldJobs();
        InterpretationWorker worker =
                new InterpretationWorker(queue, jobs, null, Duration.ofMillis(10), Duration.ofSeconds(5), 2);
        queue.enqueue(UUID.randomUUID());
        worker.start();
        waitUntil(() -> jobs.running.get() == 1);

        Thread opener = Thread.ofVirtual().start(() -> {
            try {
                TimeUnit.MILLISECONDS.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            jobs.gate.countDown();
        });
        worker.stop();
        opener.join();

        assertThat(jobs.finished.get()).as("돌던 잡은 끝까지 갔다").isEqualTo(1);
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < until) {
            TimeUnit.MILLISECONDS.sleep(5);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
