package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 스윕이 곧 부팅 복구다. 서버가 간헐적으로 뜨는 동안 큐에서 사라진 잡과 죽은 워커가 쥔 잡이 모두
 * 여기서 되살아나야 한다 — 진실이 Redis가 아니라 {@code status}라는 것의 실제 증명이다.
 */
class SweepInterpretationJobsTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:10:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Duration PENDING_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration RUNNING_TIMEOUT = Duration.ofMinutes(5);
    private static final int MAX_ATTEMPTS = 3;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /** 큐가 통째로 사라져도 PENDING인 잡은 남아 있다. 스윕이 그것을 다시 싣는다. */
    @Test
    void requeuesAPendingJobTheQueueLost() {
        InterpretationJob lost = jobs.save(job(NOW.minusSeconds(60)));
        jobs.save(job(NOW));

        sweep().sweep();

        assertThat(queue.enqueued()).containsExactly(lost.id());
    }

    /** 워커가 잡을 쥔 채로 죽으면 그 잡은 RUNNING으로 굳는다. 되돌리지 않으면 영원히 남는다. */
    @Test
    void revivesAJobAbandonedByADeadWorker() {
        InterpretationJob abandoned = jobs.save(job(NOW.minusSeconds(600)));
        jobs.claim(abandoned.id(), NOW.minusSeconds(600));

        sweep().sweep();

        assertThat(jobs.findById(abandoned.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).containsExactly(abandoned.id());
    }

    /** 아직 돌고 있는 워커의 잡을 빼앗지 않는다. */
    @Test
    void leavesAJobThatIsStillRunningAlone() {
        InterpretationJob running = jobs.save(job(NOW.minusSeconds(600)));
        jobs.claim(running.id(), NOW.minusSeconds(10));

        sweep().sweep();

        assertThat(jobs.findById(running.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.RUNNING);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 되살리기만 있고 고정이 없으면 죽은 워커가 남긴 잡이 큐와 DB 사이를 영원히 오간다. */
    @Test
    void pinsAnExhaustedJobToFailedInsteadOfRevivingItAgain() {
        InterpretationJob exhausted = jobs.save(job(NOW.minusSeconds(600)));
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            jobs.claim(exhausted.id(), NOW.minusSeconds(600));
            jobs.release(exhausted.id(), "boom");
        }

        sweep().sweep();

        assertThat(jobs.findById(exhausted.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(queue.enqueued()).isEmpty();
    }

    private InterpretationJob job(Instant createdAt) {
        return InterpretationJob.direct(USER_ID, "내일 3시에 회의", List.of(), createdAt);
    }

    private SweepInterpretationJobs sweep() {
        return new SweepInterpretationJobs(
                jobs, queue, PENDING_TIMEOUT, RUNNING_TIMEOUT, MAX_ATTEMPTS, 100, Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
