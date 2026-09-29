package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputRequiredException;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

/**
 * 상한 <b>바로 그 숫자</b>에서 무엇이 갈리는지 본다. 한 칸 남았을 때, 딱 맞을 때, 이미 넘겼을 때 —
 * 셋 중 하나만 틀려도 사용자는 59번째에서 막히거나 61번째까지 쓴다.
 *
 * <p>막는 방식이 거절이 아니라 <b>보류</b>라는 것도 여기서 고정한다. 사용자는 사진을 찍고 올리고
 * 제출까지 마친 뒤에 이 자리에 닿는다.
 */
class MonthlyQuotaLimitBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-15T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /** 한 칸 남았으면 통과한다. 여기서 막히면 상한이 광고한 숫자보다 하나 작아진다. */
    @Test
    void acceptsTheRequestThatFillsTheVeryLastSlot() {
        // 앞의 것들은 공유하기로 보낸다. 앱 안에서 보낸 말은 앞의 것이 도는 동안 한 묶음에 모여 한도 셈과 섞인다.
        InterpretationQuota quota = quotaOf(3);
        EnqueueInterpretation enqueue = enqueueWith(quota);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.SHARE, null, "첫 번째", List.of(), List.of(), false, false);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.SHARE, null, "두 번째", List.of(), List.of(), false, false);

        InterpretationJob last = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "세 번째", List.of(), List.of(), false, false);

        assertThat(last.status()).as("상한이 3이면 세 번째까지는 통과한다").isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).contains(last.id());
        assertThat(quota.used(USER_ID)).isEqualTo(3);
    }

    /** 그 다음 한 건이 갈리는 자리다. 큐에 실리지 않는 것이 보류의 실체다 — 워커가 집으면 돈이 나간다. */
    @Test
    void holdsTheFirstRequestPastTheLimitWithoutQueueingIt() {
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation enqueue = enqueueWith(quota);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);

        InterpretationJob held = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "한 건 더", List.of(), List.of(), false, false);

        assertThat(held.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(held.chargedAt()).as("붙잡힌 것은 아직 아무것도 깎지 않았다").isNull();
        assertThat(queue.enqueued()).as("붙잡힌 것은 아무도 집지 않는다").doesNotContain(held.id());
        assertThat(quota.used(USER_ID)).as("사용량은 상한을 넘어가지 않는다").isEqualTo(1);
    }

    /**
     * 이미 상한을 넘긴 상태에서도 판정은 같아야 한다. 요금제가 내려가거나 경쟁 요청 몇 건이 함께
     * 통과하면 실제로 {@code used > limit}이 된다 — 그때 {@code used == limit}만 보고 있으면 열린다.
     */
    @Test
    void keepsHoldingWhenUsageIsAlreadyPastTheLimit() {
        chargeDirectly(3);
        InterpretationQuota quota = quotaOf(2);

        assertThat(quota.used(USER_ID)).isEqualTo(3);
        assertThat(quota.hasRemaining(USER_ID)).isFalse();
        assertThat(enqueueWith(quota)
                        .enqueueUserSubmitted(
                                USER_ID,
                                InterpretationEntryPoint.DIRECT,
                                null,
                                "한 건 더",
                                List.of(),
                                List.of(),
                                false,
                                false)
                        .status())
                .as("넘긴 상태에서도 새 요청은 붙잡힌다")
                .isEqualTo(InterpretationJobStatus.HELD);
    }

    /** 상한이 0인 요금제. 첫 요청부터 붙잡히고, 그래도 입력은 보존된다. */
    @Test
    void holdsEveryRequestWhenTheLimitIsZero() {
        InterpretationQuota quota = quotaOf(0);

        InterpretationJob held = enqueueWith(quota)
                .enqueueUserSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.DIRECT,
                        null,
                        "처음이자 마지막",
                        List.of("me/a.png"),
                        List.of(),
                        false,
                        false);

        assertThat(held.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(held.objectKeys()).as("사용자가 이미 올린 것은 버리지 않는다").containsExactly("me/a.png");
        assertThat(queue.enqueued()).isEmpty();
        assertThat(quota.used(USER_ID)).isZero();
    }

    /**
     * 화면이 그리는 "52 / 60"과 막는 판정이 같은 셈이라는 약속. 두 숫자가 어긋나면 사용자는 아직
     * 남았다고 적힌 화면에서 막힌다.
     */
    @Test
    void flipsHasRemainingExactlyAtTheLimit() {
        InterpretationQuota quota = quotaOf(2);

        chargeDirectly(1);
        assertThat(quota.hasRemaining(USER_ID)).as("한 칸 남았을 때는 열려 있다").isTrue();

        chargeDirectly(1);
        assertThat(quota.used(USER_ID)).isEqualTo(quota.limit(USER_ID));
        assertThat(quota.hasRemaining(USER_ID)).as("딱 채운 순간 닫힌다").isFalse();
        assertThatThrownBy(() -> quota.requireRemaining(USER_ID))
                .isInstanceOf(PlanLimitExceededException.class)
                .extracting(failure -> ((PlanLimitExceededException) failure).limit())
                .isEqualTo(PlanLimit.MONTHLY_INTERPRETATION_LIMIT);
    }

    /**
     * <b>재시도는 모델을 새로 부른다.</b> 한도를 다 쓴 사용자가 재시도만으로 계속 부를 수 있으면,
     * 만들어진 잡은 세어지므로 다음 달 한도를 먹으면서 이번 달 상한은 통과하는 상태가 된다.
     */
    @Test
    void countsARetryAgainstTheSameMonthlyQuota() {
        InterpretationQuota quota = quotaOf(1);
        InterpretationJob original = finished("원문");

        assertThat(quota.used(USER_ID)).as("원본 한 건으로 이미 다 썼다").isEqualTo(1);
        assertThatThrownBy(() -> retryWith(quota).retry(USER_ID, original.id(), "치과 말한 거예요"))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    /** 반대쪽 가장자리. 한 칸 남았으면 재시도도 통과하고, 그 한 건이 마지막 칸을 채운다. */
    @Test
    void letsARetryThroughWhenExactlyOneSlotIsLeft() {
        InterpretationQuota quota = quotaOf(2);
        InterpretationJob original = finished("원문");

        InterpretationJob retried = retryWith(quota).retry(USER_ID, original.id(), "치과 말한 거예요");

        assertThat(retried.chargedAt()).as("재시도도 그 자리에서 한 칸을 깎는다").isEqualTo(NOW);
        assertThat(quota.used(USER_ID)).isEqualTo(2);
        assertThat(quota.hasRemaining(USER_ID)).isFalse();
    }

    /**
     * <b>워커 안의 재시도는 세지 않는다.</b> 같은 잡 행을 되돌려 다시 싣는 것이라 행이 늘지 않는다 —
     * 우리 쪽 실패로 사용자의 한도를 깎지 않는다는 뜻이다.
     */
    @Test
    void doesNotChargeAgainWhenTheWorkerRetriesTheSameRow() {
        InterpretationQuota quota = quotaOf(1);
        InterpretationJob job = enqueueWith(quota)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "원문", List.of(), List.of(), false, false);

        jobs.claim(job.id(), NOW);
        jobs.release(job.id(), "provider timed out");
        jobs.claim(job.id(), NOW);

        assertThat(jobs.findById(job.id()).orElseThrow().attempts()).isEqualTo(2);
        assertThat(quota.used(USER_ID)).as("두 번 돌아도 깎인 것은 한 번이다").isEqualTo(1);
    }

    /**
     * <b>연동에서 흘러들어온 것은 세지도 막지도 않는다.</b> 상한에 딱 걸린 순간에도 그대로 들어와야
     * 한다 — 사용자를 막는 것과 앱이 일하는 것은 다른 문제다.
     */
    @Test
    void doesNotCountMessengerInputEvenWhenTheUserIsExactlyAtTheLimit() {
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation enqueue = enqueueWith(quota);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);

        InterpretationJob received = enqueue.enqueueRoomPosts(
                        USER_ID, "slack", RoomJobs.bundleOrigin(), List.of(RoomJobs.post("내일 3시 회의요", NOW)))
                .orElseThrow();

        assertThat(received.status()).as("붙잡지 않는다").isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(received.chargedAt()).as("깎지도 않는다").isNull();
        assertThat(queue.enqueued()).contains(received.id());
        assertThat(quota.used(USER_ID)).isEqualTo(1);
    }

    /** 상한은 사람마다 따로다. 남이 다 썼다고 내 첫 요청이 붙잡히면 안 된다. */
    @Test
    void keepsOneUsersExhaustedQuotaOffAnother() {
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation enqueue = enqueueWith(quota);
        UUID otherUserId = UUID.randomUUID();
        enqueue.enqueueUserSubmitted(
                otherUserId, InterpretationEntryPoint.DIRECT, null, "남의 것", List.of(), List.of(), false, false);
        enqueue.enqueueUserSubmitted(
                otherUserId, InterpretationEntryPoint.DIRECT, null, "남이 붙잡힌 것", List.of(), List.of(), false, false);

        InterpretationJob mine = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "내 것", List.of(), List.of(), false, false);

        assertThat(mine.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(quota.used(USER_ID)).as("남의 사용량이 내 칸에 섞이지 않는다").isEqualTo(1);
        assertThat(quota.used(otherUserId)).isEqualTo(1);
    }

    /**
     * 빈 입력은 한도와 상관없이 거절이다. 붙잡아 두는 판정이 앞으로 나오면 보관함에 아무것도 없는
     * 요청이 쌓이고, 그것은 풀어도 해석할 것이 없다.
     */
    @Test
    void stillRefusesAnEmptyInputInsteadOfHoldingIt() {
        EnqueueInterpretation enqueue = enqueueWith(quotaOf(0));

        assertThatThrownBy(() -> enqueue.enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "  ", List.of(), List.of(), false, false))
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThat(jobs.findHeldPage(USER_ID, null, 100))
                .as("빈 요청은 보관함에도 남지 않는다")
                .isEmpty();
    }

    /** 상한은 요금제마다 다르다. 같은 날 같은 양을 써도 구독자는 통과하고 무료는 막힌다. */
    @Test
    void appliesEachUsersOwnLimitBecausePlansDiffer() {
        // 앞의 것들은 공유하기로 보낸다. 앱 안에서 보낸 말은 앞의 것이 도는 동안 한 묶음에 모여 한도 셈과 섞인다.
        UUID subscriber = UUID.randomUUID();
        InterpretationQuota quota = new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                (UserLimit) userId -> userId.equals(subscriber) ? 3 : 1);
        EnqueueInterpretation enqueue = enqueueWith(quota);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.SHARE, null, "무료 첫 번째", List.of(), List.of(), false, false);
        enqueue.enqueueUserSubmitted(
                subscriber, InterpretationEntryPoint.SHARE, null, "구독 첫 번째", List.of(), List.of(), false, false);

        InterpretationJob free = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "무료 두 번째", List.of(), List.of(), false, false);
        InterpretationJob paid = enqueue.enqueueUserSubmitted(
                subscriber, InterpretationEntryPoint.DIRECT, null, "구독 두 번째", List.of(), List.of(), false, false);

        assertThat(free.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(paid.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(quota.limit(subscriber)).isEqualTo(3);
        assertThat(quota.limit(USER_ID)).isEqualTo(1);
    }

    private EnqueueInterpretation enqueueWith(InterpretationQuota quota) {
        return new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private RetryInterpretationJob retryWith(InterpretationQuota quota) {
        return new RetryInterpretationJob(jobs, queue, Runnable::run, quota, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private InterpretationQuota quotaOf(int monthlyLimit) {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                monthlyLimit);
    }

    /** 상한 검사를 지나지 않고 사용량만 만든다. 이미 넘겨 버린 상태를 세우는 데 쓴다. */
    private void chargeDirectly(int count) {
        for (int index = 0; index < count; index++) {
            jobs.save(InterpretationJob.userSubmitted(
                    USER_ID,
                    InterpretationEntryPoint.DIRECT,
                    new InterpretationMessage(null, "이미 쓴 것 " + index, List.of(), List.of(), NOW, null),
                    false,
                    false));
        }
    }

    /** 다시 보낼 수 있는 상태의 원본 하나. 한 칸을 깎은 채로 남는다. */
    private InterpretationJob finished(String text) {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(job.id(), NOW);
        jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        return jobs.findById(job.id()).orElseThrow();
    }
}
