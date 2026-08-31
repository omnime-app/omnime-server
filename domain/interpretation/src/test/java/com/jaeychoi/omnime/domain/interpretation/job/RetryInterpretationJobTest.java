package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 무엇을 다시 보낼 수 있고, 다시 보낸 것이 무엇으로 남는가. */
class RetryInterpretationJobTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final RetryInterpretationJob retry =
            new RetryInterpretationJob(jobs, queue, Clock.fixed(NOW, ZoneOffset.UTC));

    /** 실패보다 흔한 경우다 — 뭔가 찾긴 했는데 내가 뜻한 일정이 아니다. */
    @Test
    void 일정을_찾은_요청도_다시_보낼_수_있다() {
        InterpretationJob done = finished(InterpretationJobStatus.DONE, "내일 3시 치과", List.of());

        InterpretationJob retried = retry.retry(USER_ID, done.id(), null);

        assertThat(retried.id()).isNotEqualTo(done.id());
        assertThat(retried.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).contains(retried.id());
    }

    @Test
    void 일정을_찾지_못한_요청도_실패한_요청도_다시_보낼_수_있다() {
        InterpretationJob noSchedule = finished(InterpretationJobStatus.NO_SCHEDULE, "잡담", List.of());
        InterpretationJob failed = finished(InterpretationJobStatus.FAILED, "원문", List.of());

        assertThat(retry.retry(USER_ID, noSchedule.id(), null)).isNotNull();
        assertThat(retry.retry(USER_ID, failed.id(), null)).isNotNull();
    }

    @Test
    void 아직_끝나지_않은_요청은_다시_보내지_않는다() {
        InterpretationJob pending = jobs.save(InterpretationJob.direct(USER_ID, "분석 중", List.of(), NOW));

        assertThatThrownBy(() -> retry.retry(USER_ID, pending.id(), null))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    @Test
    void 무엇의_재시도인지_남는다() {
        InterpretationJob original = finished(InterpretationJobStatus.NO_SCHEDULE, "원문", List.of());

        InterpretationJob retried = retry.retry(USER_ID, original.id(), null);

        assertThat(retried.retriedFromJobId()).isEqualTo(original.id());
    }

    /** 원본이 그대로 남아야 "다시 시도했다"가 기록에 보인다. */
    @Test
    void 다시_보내도_원본은_그대로_남는다() {
        InterpretationJob original = finished(InterpretationJobStatus.FAILED, "원문", List.of());

        retry.retry(USER_ID, original.id(), null);

        assertThat(jobs.findById(original.id()))
                .get()
                .extracting(InterpretationJob::status)
                .isEqualTo(InterpretationJobStatus.FAILED);
    }

    @Test
    void 보충_설명은_원문_뒤에_덧붙는다() {
        InterpretationJob original = finished(InterpretationJobStatus.DONE, "회식하자", List.of());

        InterpretationJob retried = retry.retry(USER_ID, original.id(), "다음 주 금요일 7시야");

        assertThat(retried.inputText())
                .contains("회식하자")
                .contains("다음 주 금요일 7시야")
                .contains("USER CORRECTION:");
    }

    /** 사진만 올린 요청에는 덧붙일 원문이 없다. 설명만으로도 다시 읽게 해야 한다. */
    @Test
    void 원문이_없는_사진_요청에는_보충_설명만_남는다() {
        InterpretationJob original = finished(InterpretationJobStatus.NO_SCHEDULE, null, List.of("uploads/a.jpg"));

        InterpretationJob retried = retry.retry(USER_ID, original.id(), "9월 시간표야");

        assertThat(retried.inputText()).isEqualTo("USER CORRECTION: 9월 시간표야");
        assertThat(retried.inputObjectKeys()).containsExactly("uploads/a.jpg");
    }

    /** 다시 보낸 것은 제공자가 아니라 사용자다. 원본 메시지에는 잡이 하나라는 제약도 있다. */
    @Test
    void 메신저에서_온_요청을_다시_보내면_직접_입력이_된다() {
        InterpretationJob fromSlack =
                jobs.save(InterpretationJob.fromReceivedMessage(USER_ID, "slack", "회의 3시", UUID.randomUUID(), NOW));
        jobs.claim(fromSlack.id(), NOW);
        jobs.finishNoSchedule(fromSlack.id(), NOW);

        InterpretationJob retried = retry.retry(USER_ID, fromSlack.id(), null);

        assertThat(retried.inputSource()).isEqualTo("text");
        assertThat(retried.sourceMessageId()).isNull();
        assertThat(retried.retriedFromJobId()).isEqualTo(fromSlack.id());
    }

    @Test
    void 남의_요청은_다시_보내지_않는다() {
        InterpretationJob original = finished(InterpretationJobStatus.FAILED, "원문", List.of());

        assertThatThrownBy(() -> retry.retry(UUID.randomUUID(), original.id(), null))
                .isInstanceOf(InterpretationJobNotFoundException.class);
    }

    /** 사슬을 끊는 두 규칙 중 하나. 같은 원본을 여러 번 누르면 AI 호출만 늘어난다. */
    @Test
    void 같은_요청을_두_번_다시_보내지_못한다() {
        InterpretationJob original = finished(InterpretationJobStatus.NO_SCHEDULE, "원문", List.of());
        retry.retry(USER_ID, original.id(), null);

        assertThatThrownBy(() -> retry.retry(USER_ID, original.id(), null))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    /** 나머지 하나. 재시도의 재시도가 열려 있으면 사슬이 무한히 길어진다. */
    @Test
    void 재시도로_생긴_요청은_다시_보내지_못한다() {
        InterpretationJob original = finished(InterpretationJobStatus.FAILED, "원문", List.of());
        InterpretationJob retried = retry.retry(USER_ID, original.id(), null);
        jobs.claim(retried.id(), NOW);
        jobs.finishNoSchedule(retried.id(), NOW);

        assertThatThrownBy(() -> retry.retry(USER_ID, retried.id(), null))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    private InterpretationJob finished(InterpretationJobStatus status, String text, List<String> objectKeys) {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, text, objectKeys, NOW));
        jobs.claim(job.id(), NOW);
        switch (status) {
            case DONE -> jobs.finishDone(job.id(), UUID.randomUUID(), NOW);
            case NO_SCHEDULE -> jobs.finishNoSchedule(job.id(), NOW);
            default -> jobs.finishFailed(job.id(), "AiGatewayException: 502", NOW);
        }
        return jobs.findById(job.id()).orElseThrow();
    }
}
