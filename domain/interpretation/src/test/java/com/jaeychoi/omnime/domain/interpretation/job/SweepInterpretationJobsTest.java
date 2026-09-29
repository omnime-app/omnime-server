package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;

/**
 * 스윕이 곧 부팅 복구다. 서버가 간헐적으로 뜨는 동안 큐에서 사라진 잡과 죽은 워커가 쥔 잡이 모두
 * 여기서 되살아나야 한다 — 진실이 Redis가 아니라 {@code status}라는 것의 실제 증명이다.
 */
class SweepInterpretationJobsTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:10:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Duration PENDING_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration RUNNING_TIMEOUT = Duration.ofMinutes(5);
    /** 한 건에 허용하는 총 시간. 타임아웃보다 넉넉해야 그 안에서 재시도가 실제로 돈다. */
    private static final Duration JOB_DEADLINE = Duration.ofMinutes(30);

    private static final int MAX_ATTEMPTS = 3;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final List<InterpretationEvent> published = new ArrayList<>();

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
        return InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), createdAt, null),
                false,
                false);
    }

    /**
     * <b>사용자가 기다리는 것은 시도가 아니라 시간이다.</b> 5분 타임아웃을 세 번 재시도하면 15분을
     * 아무 소식 없이 기다리게 된다 — 실제로 그렇게 끝난 잡이 있었다.
     */
    @Test
    void failsAJobThatBlewItsTimeBudgetEvenWithAttemptsLeft() {
        InterpretationJob slow = jobs.save(job(NOW.minus(JOB_DEADLINE).minusSeconds(1)));
        jobs.claim(slow.id(), NOW.minusSeconds(5));

        sweep().sweep();

        InterpretationJob failed = jobs.findById(slow.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(failed.failureReason())
                .as("다시 보내는 것 말고 할 일이 없다는 뜻이다")
                .isEqualTo(InterpretationFailureReason.TIMED_OUT);
        assertThat(failed.attempts()).as("시도가 남아 있어도 시간이 끝나면 끝이다").isLessThan(MAX_ATTEMPTS);
    }

    /** 예산 안에 있는 잡은 건드리지 않는다. 시간이 남았는데 끝내면 멀쩡한 해석을 버리는 것이다. */
    @Test
    void leavesAJobThatIsStillInsideItsBudget() {
        InterpretationJob young = jobs.save(job(NOW.minusSeconds(90)));
        jobs.claim(young.id(), NOW.minusSeconds(90));

        sweep().sweep();

        assertThat(jobs.findById(young.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.RUNNING);
        assertThat(published).isEmpty();
    }

    /**
     * <b>실패를 적어 두고 말하지 않는 것은 감추는 것과 같다.</b> 이 경로로 죽은 잡은 사건이 나가지
     * 않아서, 화면이 "분석 중"에 멈춘 채 사용자가 직접 새로고침하기 전까지 끝났다는 사실조차 닿지
     * 않았다.
     */
    @Test
    void tellsTheUserAboutEveryJobItPinsToFailed() {
        InterpretationJob exhausted = jobs.save(job(NOW.minusSeconds(600)));
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            jobs.claim(exhausted.id(), NOW.minusSeconds(600));
            jobs.release(exhausted.id(), "boom");
        }
        InterpretationJob expired = jobs.save(job(NOW.minus(JOB_DEADLINE).minusSeconds(1)));

        sweep().sweep();

        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsOnly(InterpretationEventType.INTERPRETATION_COMPLETED);
        assertThat(published)
                .extracting(InterpretationEvent::jobId)
                .containsExactlyInAnyOrder(exhausted.id(), expired.id());
    }

    /** 되살리기와 다시 싣기는 끝난 것이 아니다. 알릴 것도 없다. */
    @Test
    void saysNothingWhenItOnlyRevivesAJob() {
        InterpretationJob abandoned = jobs.save(job(NOW.minusSeconds(600)));
        jobs.claim(abandoned.id(), NOW.minusSeconds(600));

        sweep().sweep();

        assertThat(published).isEmpty();
    }

    /** 시간을 넘겨 고정한 대화 요청 뒤에 기다리던 묶음은 그 자리에서 올라간다. 고정만 하고 두면 묶음이 영원히 기다린다. */
    @Test
    void promotesTheBundleWaitingBehindAConversationRequestItExpires() {
        InterpretationJob expired = jobs.save(job(NOW.minus(JOB_DEADLINE).minusSeconds(1)));
        InterpretationJob bundle = jobs.save(job(NOW.minusSeconds(5)).waiting());

        sweep().sweep();

        assertThat(jobs.findById(expired.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.FAILED);
        InterpretationJob promoted = jobs.findById(bundle.id()).orElseThrow();
        assertThat(promoted.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(promoted.queuedAt()).as("시간 예산은 올라선 때부터 잰다").isEqualTo(NOW);
        assertThat(queue.enqueued()).containsExactly(bundle.id());
    }

    /** 워커가 끝을 적고 올려 보내기 전에 죽으면 아무도 묶음을 부르지 않는다. 스윕이 되찾는다. */
    @Test
    void recoversABundleLeftWaitingWithNothingAheadOfIt() {
        InterpretationJob finished = jobs.save(job(NOW.minusSeconds(60)));
        jobs.claim(finished.id(), NOW.minusSeconds(60));
        jobs.finishDone(finished.id(), UUID.randomUUID(), NOW.minusSeconds(50));
        InterpretationJob orphan = jobs.save(job(NOW.minusSeconds(55)).waiting());

        sweep().sweep();

        assertThat(jobs.findById(orphan.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).containsExactly(orphan.id());
    }

    /**
     * 앞의 대화 요청이 아직 돌면 기다리는 묶음을 건드리지 않는다. 묶음은 큐에 실린 적이 없으므로 오래 기다려도 유실도 시간
     * 초과도 아니다 — 예산은 올라선 뒤부터 잰다.
     */
    @Test
    void leavesABundleWaitingWhileTheRequestAheadIsStillRead() {
        InterpretationJob running = jobs.save(job(NOW.minusSeconds(20)));
        jobs.claim(running.id(), NOW.minusSeconds(10));
        InterpretationJob bundle =
                jobs.save(job(NOW.minus(JOB_DEADLINE).minusSeconds(60)).waiting());

        sweep().sweep();

        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(queue.enqueued()).isEmpty();
        assertThat(published).isEmpty();
    }

    private SweepInterpretationJobs sweep() {
        return new SweepInterpretationJobs(
                jobs,
                queue,
                published::add,
                PENDING_TIMEOUT,
                RUNNING_TIMEOUT,
                JOB_DEADLINE,
                MAX_ATTEMPTS,
                100,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC)));
    }
}
