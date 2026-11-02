package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 무엇을 다시 보낼 수 있고, 다시 보낸 것이 무엇으로 남는가. */
class RetryInterpretationJobTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final RetryInterpretationJob retry =
            new RetryInterpretationJob(jobs, queue, Runnable::run, quotaOf(1000), Clock.fixed(NOW, ZoneOffset.UTC));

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
        InterpretationJob pending = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "분석 중", List.of(), List.of(), NOW, null),
                false,
                false));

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

    /**
     * 덧붙인 한 줄은 원문에 이어 붙지 않고 <b>새 말</b>이 된다. 보낸 때가 다시 보낸 때라야 사흘 뒤에 적은 "내일"이 사흘 뒤의
     * 다음 날로 읽힌다. 원문의 말은 처음 보낸 때를 그대로 든다.
     */
    @Test
    void 보충_설명은_다시_보낸_때의_새_말로_뒤에_붙는다() {
        InterpretationJob original = finished(InterpretationJobStatus.DONE, "회식하자", List.of());
        Instant threeDaysLater = NOW.plus(java.time.Duration.ofDays(3));
        RetryInterpretationJob later = new RetryInterpretationJob(
                jobs, queue, Runnable::run, quotaOf(1000), Clock.fixed(threeDaysLater, ZoneOffset.UTC));

        InterpretationJob retried = later.retry(USER_ID, original.id(), "다음 주 금요일 7시야");

        assertThat(retried.messages())
                .extracting(InterpretationMessage::text, InterpretationMessage::sentAt)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("회식하자", NOW),
                        org.assertj.core.groups.Tuple.tuple("USER CORRECTION: 다음 주 금요일 7시야", threeDaysLater));
    }

    /** 사진만 올린 요청에는 글이 없다. 설명만으로도 다시 읽게 해야 하고, 사진은 원본의 말에 그대로 있다. */
    @Test
    void 원문이_없는_사진_요청에는_보충_설명이_새_말로_붙는다() {
        InterpretationJob original = finished(InterpretationJobStatus.NO_SCHEDULE, null, List.of("uploads/a.jpg"));

        InterpretationJob retried = retry.retry(USER_ID, original.id(), "9월 시간표야");

        assertThat(retried.messages()).hasSize(2);
        assertThat(retried.messages().getLast().text()).isEqualTo("USER CORRECTION: 9월 시간표야");
        assertThat(retried.objectKeys()).containsExactly("uploads/a.jpg");
    }

    /** 설명 없이 다시 보내면 원본의 말을 그대로 다시 읽는다. 빈 말을 덧붙이지 않는다. */
    @Test
    void 설명_없이_다시_보내면_원본의_말만_옮긴다() {
        InterpretationJob original = finished(InterpretationJobStatus.FAILED, "원문", List.of());

        InterpretationJob retried = retry.retry(USER_ID, original.id(), "  ");

        assertThat(retried.messages()).containsExactlyElementsOf(original.messages());
    }

    /** 앱이 붙인 id는 처음 보낸 그 한 번을 가리킨다. 옮겨 오면 같은 말을 다시 보낸 앱이 재시도를 돌려받는다. */
    @Test
    void 다시_보낸_요청은_앱이_붙인_id를_옮겨_오지_않는다() {
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob original = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(clientMessageId, "원문", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(original.id(), NOW);
        jobs.finishNoSchedule(original.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        InterpretationJob retried = retry.retry(USER_ID, original.id(), null);

        assertThat(retried.messages())
                .extracting(InterpretationMessage::clientMessageId)
                .containsOnlyNulls();
        assertThat(jobs.findByClientMessageId(USER_ID, clientMessageId))
                .get()
                .extracting(InterpretationJob::id)
                .isEqualTo(original.id());
    }

    /** 다시 보낸 것은 제공자가 아니라 사용자다. 원본 메시지에는 잡이 하나라는 제약도 있다. */
    @Test
    void 메신저에서_온_요청을_다시_보내면_직접_입력이_된다() {
        InterpretationJob fromSlack = jobs.save(RoomJobs.single(USER_ID, "slack", "회의 3시", NOW));
        jobs.claim(fromSlack.id(), NOW);
        jobs.finishNoSchedule(fromSlack.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        InterpretationJob retried = retry.retry(USER_ID, fromSlack.id(), null);

        assertThat(retried.inputSource()).isEqualTo("text");
        assertThat(retried.roomOrigin()).isNull();
        assertThat(retried.messages())
                .allSatisfy(message -> assertThat(message.post()).isNull());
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
     * <b>"다시 시도"는 두 번째 기회다.</b> 세 번째, 네 번째가 되는 순간 그것은 같은 요청을 계속
     * 붙들고 있는 것이고, 새로 쓰는 편이 빠르고 결과도 낫다.
     *
     * <p>한때 보충 설명을 적으면 사슬을 이어갈 수 있게 열어 둔 적이 있다. 그러자 기록은 막고 제안
     * 카드는 여는 상태가 되어, 같은 "다시 보내기"가 어디서 눌렀는지에 따라 되고 안 됐다.
     */
    @Test
    void 재시도로_생긴_요청은_다시_보내지_못한다() {
        InterpretationJob retried = retriedOnce();

        assertThatThrownBy(() -> retry.retry(USER_ID, retried.id(), null))
                .isInstanceOf(InterpretationJobNotRetryableException.class);
        assertThatThrownBy(() -> retry.retry(USER_ID, retried.id(), "지난주에 잡은 주간 회의 말하는 거야"))
                .as("보충 설명을 적어도 열리지 않는다")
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
        InterpretationJob original = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "원문", List.of(), List.of(), NOW, null),
                false,
                false));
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
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }

    /** 실패로 끝난 이어 찾기를 다시 보내면 같은 앞 요청을 잇는다 — 기준 없이 사진 전체를 다시 읽지 않게. */
    @Test
    void retryingAFailedContinuationKeepsContinuingTheSameRequest() {
        InterpretationJob photos = finished(InterpretationJobStatus.DONE, "사진 속 일정", List.of("photos/a.jpg"));
        InterpretationJob continued = continuation(photos, InterpretationJobStatus.FAILED);

        InterpretationJob retried = retry.retry(USER_ID, continued.id(), null);

        assertThat(retried.continuesRequestId()).isEqualTo(photos.id());
        assertThat(retried.objectKeys()).containsExactly("photos/a.jpg");
    }

    /** 실패가 아닌 이어 찾기는 이미 앞 요청을 이었다 — 다시 보내면 409이고 한도를 깎지 않는다. */
    @Test
    void retryingAContinuationThatFoundNothingIsAlreadyContinued() {
        InterpretationJob photos = finished(InterpretationJobStatus.DONE, "사진 속 일정", List.of("photos/a.jpg"));
        InterpretationJob continued = continuation(photos, InterpretationJobStatus.NO_SCHEDULE);
        long charged = jobs.countChargedWithin(USER_ID, Instant.EPOCH, NOW.plusSeconds(1));

        assertThatThrownBy(() -> retry.retry(USER_ID, continued.id(), null))
                .isInstanceOf(InterpretationContinuationException.class)
                .extracting(thrown -> ((InterpretationContinuationException) thrown).reason())
                .isEqualTo(InterpretationContinuationException.Reason.ALREADY_CONTINUED);
        assertThat(jobs.countChargedWithin(USER_ID, Instant.EPOCH, NOW.plusSeconds(1)))
                .isEqualTo(charged);
    }

    private InterpretationJob continuation(InterpretationJob original, InterpretationJobStatus status) {
        InterpretationJob job =
                jobs.save(InterpretationJob.continuing(original, null, java.util.Optional.empty(), NOW, false, false));
        jobs.claim(job.id(), NOW);
        if (status == InterpretationJobStatus.NO_SCHEDULE) {
            jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOTHING_TO_CHANGE, NOW);
        } else {
            jobs.finishFailed(job.id(), InterpretationFailureReason.PROVIDER_FAILED, "AiGatewayException: 502", NOW);
        }
        return jobs.findById(job.id()).orElseThrow();
    }

    private InterpretationJob finished(InterpretationJobStatus status, String text, List<String> objectKeys) {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, objectKeys, List.of(), NOW, null),
                false,
                false));
        jobs.claim(job.id(), NOW);
        switch (status) {
            case DONE -> jobs.finishDone(job.id(), UUID.randomUUID(), NOW);
            case NO_SCHEDULE -> jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
            default -> jobs.finishFailed(
                    job.id(), InterpretationFailureReason.PROVIDER_FAILED, "AiGatewayException: 502", NOW);
        }
        return jobs.findById(job.id()).orElseThrow();
    }

    /**
     * <b>재시도도 모델을 새로 부른다.</b> 원본이 이미 한 번 셌다고 해서 두 번째 호출이 공짜가 되지는
     * 않는다 — 빠뜨리면 한도를 다 쓴 사용자가 재시도만으로 계속 부를 수 있다.
     */
    @Test
    void refusesToRetryOnceTheMonthlyQuotaIsUsedUp() {
        InterpretationJob failed = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 회의", List.of(), List.of(), NOW, null),
                false,
                false));
        // 끝내려면 먼저 선점해야 한다. finish*는 RUNNING인 잡만 고친다 — 실제 어댑터가 그렇다.
        jobs.claim(failed.id(), NOW);
        jobs.finishNoSchedule(failed.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        RetryInterpretationJob limited =
                new RetryInterpretationJob(jobs, queue, Runnable::run, quotaOf(1), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> limited.retry(USER_ID, failed.id(), "3시야"))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    private InterpretationQuota quotaOf(int monthlyLimit) {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                monthlyLimit);
    }
}
