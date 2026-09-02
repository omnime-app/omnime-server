package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/** 무엇을 다시 보낼 수 있고, 다시 보낸 것이 무엇으로 남는가. */
class RetryInterpretationJobTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private static final int MAXIMUM_RETRY_DEPTH = 3;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final RetryInterpretationJob retry =
            new RetryInterpretationJob(jobs, queue, MAXIMUM_RETRY_DEPTH, Clock.fixed(NOW, ZoneOffset.UTC));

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
        jobs.finishNoSchedule(fromSlack.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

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

    /**
     * 보충 설명 없이 사슬을 이어갈 수는 없다. 같은 입력을 그대로 다시 보내는 것은 같은 답을 부른다.
     */
    @Test
    void 재시도로_생긴_요청은_설명_없이_다시_보내지_못한다() {
        InterpretationJob retried = retriedOnce();

        assertThatThrownBy(() -> retry.retry(USER_ID, retried.id(), null))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    /**
     * <b>한 줄을 손으로 써 넣는 것은 새 입력이다.</b> 그것까지 막으면 첫 재시도가 빗나갔을 때 사용자가
     * 갈 곳이 없어진다 — 특히 취소는 대신 만들 것도 없어 완전한 막다른 길이 된다.
     */
    @Test
    void 보충_설명을_적으면_재시도의_재시도가_열린다() {
        InterpretationJob retried = retriedOnce();

        InterpretationJob again = retry.retry(USER_ID, retried.id(), "지난주에 잡은 주간 회의 말하는 거야");

        assertThat(again.retriedFromJobId()).isEqualTo(retried.id());
        assertThat(again.retryDepth()).isEqualTo(2);
        assertThat(again.inputText()).contains("지난주에 잡은 주간 회의 말하는 거야");
    }

    /** 사람이 매번 한 줄씩 써야 하므로 실제로 닿을 일이 거의 없는, 폭주를 막는 안전선이다. */
    @Test
    void 사슬은_상한까지만_이어진다() {
        InterpretationJob job = retriedOnce();
        for (int depth = 2; depth <= MAXIMUM_RETRY_DEPTH; depth++) {
            job = retry.retry(USER_ID, job.id(), "설명 " + depth);
            jobs.claim(job.id(), NOW);
            jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
            job = jobs.findById(job.id()).orElseThrow();
        }

        InterpretationJob atLimit = job;
        assertThat(atLimit.retryDepth()).isEqualTo(MAXIMUM_RETRY_DEPTH);
        assertThatThrownBy(() -> retry.retry(USER_ID, atLimit.id(), "한 번 더"))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
    }

    /**
     * 다시 물어본 것이니 옛 답은 버린다. 그러지 않으면 재시도가 낳은 제안과 옛 제안이 인박스에 함께
     * 쌓여 같은 일정이 두 번 보인다.
     */
    /**
     * <b>보내는 순간에는 거두지 않는다.</b> 재시도가 빈손으로 끝나면 원본도 새 제안도 없는 막다른
     * 길이 남기 때문이다. 거두는 일은 결과가 나온 뒤 {@link SupersedeRetriedProposals}가 한다.
     */
    @Test
    void 다시_보내는_동안에는_원본의_제안이_그대로_남는다() {
        InterpretationJob original = jobs.save(InterpretationJob.direct(USER_ID, "원문", List.of(), NOW));
        jobs.claim(original.id(), NOW);
        ScheduleProposal pending = proposals.save(pendingProposal());
        jobs.finishDone(original.id(), pending.id(), NOW);

        retry.retry(USER_ID, original.id(), null);

        assertThat(proposals.findByIdAndUserId(pending.id(), USER_ID))
                .get()
                .extracting(ScheduleProposal::status)
                .as("결과를 모르는 채로 사용자가 볼 것을 치우지 않는다")
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 빈손으로 끝난 재시도가 한 번뿐인 기회를 태우면, 사용자는 아무것도 얻지 못한 채 길만 잃는다. */
    @Test
    void 빈손으로_끝난_재시도는_다시_보낼_기회를_쓰지_않는다() {
        InterpretationJob original = finished(InterpretationJobStatus.NO_SCHEDULE, "원문", List.of());
        InterpretationJob first = retry.retry(USER_ID, original.id(), "치과 말한 거예요");
        jobs.claim(first.id(), NOW);
        jobs.finishNoSchedule(first.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        assertThatNoException()
                .as("힌트를 새로 적는 것은 새 입력이다")
                .isThrownBy(() -> retry.retry(USER_ID, original.id(), "9월 10일 치과요"));
    }

    private InterpretationJob retriedOnce() {
        InterpretationJob original = finished(InterpretationJobStatus.FAILED, "원문", List.of());
        InterpretationJob retried = retry.retry(USER_ID, original.id(), null);
        jobs.claim(retried.id(), NOW);
        jobs.finishNoSchedule(retried.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        return jobs.findById(retried.id()).orElseThrow();
    }

    private static ScheduleProposal pendingProposal() {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "원문",
                List.of(),
                new ScheduleDraft(
                        "회의",
                        OffsetDateTime.parse("2026-09-01T09:00:00Z"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }

    private InterpretationJob finished(InterpretationJobStatus status, String text, List<String> objectKeys) {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, text, objectKeys, NOW));
        jobs.claim(job.id(), NOW);
        switch (status) {
            case DONE -> jobs.finishDone(job.id(), UUID.randomUUID(), NOW);
            case NO_SCHEDULE -> jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
            default -> jobs.finishFailed(
                    job.id(), InterpretationFailureReason.PROVIDER_FAILED, "AiGatewayException: 502", NOW);
        }
        return jobs.findById(job.id()).orElseThrow();
    }
}
