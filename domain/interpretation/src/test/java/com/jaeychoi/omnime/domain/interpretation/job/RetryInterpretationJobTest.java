package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 무엇을 다시 보낼 수 있고 무엇을 보낼 수 없는가. */
class RetryInterpretationJobTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final RetryInterpretationJob retry =
            new RetryInterpretationJob(jobs, new EnqueueInterpretation(jobs, queue, Clock.fixed(NOW, ZoneOffset.UTC)));

    @Test
    void 실패한_요청은_같은_입력으로_다시_나간다() {
        InterpretationJob failed = failedDirect("내일 3시 치과", List.of("uploads/a.jpg"));

        InterpretationJob retried = retry.retry(USER_ID, failed.id());

        assertThat(retried.id()).isNotEqualTo(failed.id());
        assertThat(retried.inputText()).isEqualTo("내일 3시 치과");
        assertThat(retried.inputObjectKeys()).containsExactly("uploads/a.jpg");
        assertThat(retried.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).contains(retried.id());
    }

    /** 실패한 줄이 남아야 "실패했다가 다시 시도했다"가 기록에 보인다. */
    @Test
    void 다시_보내도_실패한_요청은_기록에_남는다() {
        InterpretationJob failed = failedDirect("원문", List.of());

        retry.retry(USER_ID, failed.id());

        assertThat(jobs.findById(failed.id()))
                .get()
                .extracting(InterpretationJob::status)
                .isEqualTo(InterpretationJobStatus.FAILED);
    }

    @Test
    void 일정을_찾지_못한_요청은_다시_보내지_않는다() {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, "잡담", List.of(), NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishNoSchedule(job.id(), NOW);

        assertThatThrownBy(() -> retry.retry(USER_ID, job.id()))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    @Test
    void 아직_끝나지_않은_요청은_다시_보내지_않는다() {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, "분석 중", List.of(), NOW));

        assertThatThrownBy(() -> retry.retry(USER_ID, job.id()))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    /** 원본 메시지마다 잡이 하나라는 제약이 있어 두 번째 잡이 만들어지지 않는다. */
    @Test
    void 메신저에서_받은_요청은_다시_보내지_않는다() {
        InterpretationJob job =
                jobs.save(InterpretationJob.fromReceivedMessage(USER_ID, "slack", "회의 3시", UUID.randomUUID(), NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishFailed(job.id(), "boom", NOW);

        assertThatThrownBy(() -> retry.retry(USER_ID, job.id()))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    @Test
    void 남의_요청은_다시_보내지_않는다() {
        InterpretationJob failed = failedDirect("원문", List.of());

        assertThatThrownBy(() -> retry.retry(UUID.randomUUID(), failed.id()))
                .isInstanceOf(InterpretationJobNotFoundException.class);
    }

    private InterpretationJob failedDirect(String text, List<String> objectKeys) {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, text, objectKeys, NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishFailed(job.id(), "AiGatewayException: 502", NOW);
        return jobs.findById(job.id()).orElseThrow();
    }
}
