package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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

/** 요청 안에서 하는 일은 잡을 남기고 싣는 것까지다. 그 둘의 순서와 멱등성을 고정한다. */
class EnqueueInterpretationTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final EnqueueInterpretation enqueue = new EnqueueInterpretation(
            jobs,
            queue,
            Runnable::run,
            quotaOf(1000),
            new InterpretationTextLimit(anyone -> 100_000),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void leavesADirectInputPendingAndOnTheQueue() {
        InterpretationJob job = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "내일 3시에 회의", List.of(), List.of(), false, false);

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.inputSource()).isEqualTo("text");
        assertThat(queue.enqueued()).containsExactly(job.id());
    }

    /** 모달리티를 따로 저장하지 않는다. 객체 키가 있는지 하나로 정해진다. */
    @Test
    void callsAnInputWithObjectKeysAnImage() {
        InterpretationJob job = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, null, List.of("me/a.png"), List.of(), false, false);

        assertThat(job.inputSource()).isEqualTo("image");
        assertThat(job.objectKeys()).containsExactly("me/a.png");
    }

    /**
     * 기기가 받아쓴 음성은 친 글과 같은 요청으로 온다. 출처는 문이고, 한도는 친 글과 똑같이 깎는다 —
     * 모델을 부르는 것은 같은 텍스트 해석이다.
     */
    @Test
    void keepsVoiceAsTheSourceOfTranscribedSpeechAndChargesItLikeText() {
        UUID userId = UUID.randomUUID();
        InterpretationQuota quota = quotaOf(1000);
        EnqueueInterpretation counted = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));

        InterpretationJob job = counted.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.VOICE, null, "내일 3시에 회의", List.of(), List.of(), false, false);

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.inputSource()).isEqualTo("voice");
        assertThat(queue.enqueued()).containsExactly(job.id());
        assertThat(quota.used(userId)).isEqualTo(1);
    }

    @Test
    void refusesAnInputThatHasNeitherTextNorImages() {
        assertThatThrownBy(() -> enqueue.enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "  ", List.of(), List.of(), false, false))
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 메신저에서 온 것은 제공자 키가 출처다. 같은 텍스트라도 자동화 설정이 직접 입력과 다르다. 연동·방·묶음은 잡이 든다. */
    @Test
    void keepsTheProviderKeyAsTheSourceOfARoomPost() {
        RoomOrigin origin = RoomJobs.bundleOrigin();

        InterpretationJob job = enqueue.enqueueRoomPosts(
                        USER_ID, "slack", origin, List.of(RoomJobs.post("내일 3시에 회의", NOW)))
                .orElseThrow();

        assertThat(job.inputSource()).isEqualTo("slack");
        assertThat(job.roomOrigin()).isEqualTo(origin);
        assertThat(job.chargedAt()).as("사용자가 누른 것이 아니다").isNull();
    }

    /** 제공자의 재전송이 같은 글을 두 번 해석하게 두지 않는다 — 받아 둔 메시지는 요청 하나에만 담긴다. */
    @Test
    void doesNotQueueASecondJobForTheSameReceivedMessage() {
        InterpretationMessage post = RoomJobs.post("내일 3시에 회의", NOW);
        UUID connectionId = UUID.randomUUID();
        enqueue.enqueueRoomPosts(
                USER_ID, "naver_band", new RoomOrigin(connectionId, "band-1", null, null), List.of(post));

        assertThat(enqueue.enqueueRoomPosts(
                        USER_ID, "naver_band", new RoomOrigin(connectionId, "band-1", null, null), List.of(post)))
                .isEmpty();
        assertThat(queue.enqueued()).hasSize(1);
    }

    /** 나눠 주다 죽은 묶음을 다시 나눠 줘도 같은 사람 몫의 잡은 하나다 — 묶음은 연동마다 잡 하나다. */
    @Test
    void doesNotQueueASecondJobForTheSameBundleAndConnection() {
        RoomOrigin origin = RoomJobs.bundleOrigin();
        enqueue.enqueueRoomPosts(USER_ID, "slack", origin, List.of(RoomJobs.post("내일 3시에 회의", NOW)));

        assertThat(enqueue.enqueueRoomPosts(USER_ID, "slack", origin, List.of(RoomJobs.post("내일 3시에 회의", NOW))))
                .isEmpty();
        assertThat(enqueue.enqueueRoomPosts(
                        USER_ID,
                        "slack",
                        new RoomOrigin(UUID.randomUUID(), origin.externalRoomId(), origin.bundleId(), null),
                        List.of(RoomJobs.post("내일 3시에 회의", NOW))))
                .as("같은 묶음이라도 받는 사람이 다르면 따로다")
                .isPresent();
        assertThat(queue.enqueued()).hasSize(2);
    }

    /**
     * <b>세는 것은 잡이지 성공한 해석이 아니다.</b> 실패한 해석도 모델을 부른 뒤에 실패하므로 비용은
     * 이미 나갔고, 성공만 세면 실패를 반복해 상한을 우회할 수 있다.
     */
    @Test
    void holdsWhatArrivesOnceTheMonthlyQuotaIsUsedUp() {
        // 앞의 둘은 공유하기로 보낸다. 앱 안에서 보낸 말은 앞의 것이 도는 동안 한 묶음에 모이므로 한도를 세는 이 시험과 섞인다.
        UUID userId = UUID.randomUUID();
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quotaOf(2),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));

        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.SHARE, null, "첫 번째", List.of(), List.of(), false, false);
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.SHARE, null, "두 번째", List.of(), List.of(), false, false);

        InterpretationJob third = limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "세 번째", List.of(), List.of(), false, false);

        assertThat(third.status()).as("거절하지 않고 붙잡아 둔다 — 사용자가 이미 들인 것을 버리지 않는다").isEqualTo(InterpretationJobStatus.HELD);
        assertThat(queue.enqueued()).as("붙잡아 둔 것은 아무도 집지 않는다").doesNotContain(third.id());
    }

    /**
     * <b>붙잡아 둔 것은 한도를 깎지 않는다.</b> 모델을 부른 적이 없기 때문이다. 이것이 깎이면 사용량
     * 화면이 상한을 넘긴 숫자를 보여준다.
     */
    @Test
    void doesNotChargeForWhatItOnlyHeld() {
        UUID userId = UUID.randomUUID();
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));

        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "붙잡힌 것", List.of(), List.of(), false, false);
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "또 붙잡힌 것", List.of(), List.of(), false, false);

        assertThat(quota.used(userId)).isEqualTo(1);
    }

    /**
     * <b>보관함에 쌓아 둔 것으로 다음 달을 통째로 우회할 수 없다.</b> 한도를 깎는 시점이 보낸 날이면
     * 8월에 쌓아 둔 60건이 9월에 한 건도 깎지 않고 풀린다 — 결제로 밀어야 할 바로 그 자리에 구멍이
     * 뚫린다. 그래서 깎는 것은 <b>푸는 날</b>이다.
     */
    @Test
    void chargesAHeldRequestToTheMonthItIsResumedIn() {
        UUID userId = UUID.randomUUID();
        InterpretationQuota august = quotaOf(1);
        new EnqueueInterpretation(
                        jobs,
                        queue,
                        Runnable::run,
                        august,
                        new InterpretationTextLimit(anyone -> 100_000),
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .enqueueUserSubmitted(
                        userId, InterpretationEntryPoint.DIRECT, null, "8월에 보낸 것", List.of(), List.of(), false, false);
        InterpretationJob held = new EnqueueInterpretation(
                        jobs,
                        queue,
                        Runnable::run,
                        august,
                        new InterpretationTextLimit(anyone -> 100_000),
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .enqueueUserSubmitted(
                        userId, InterpretationEntryPoint.DIRECT, null, "8월에 붙잡힌 것", List.of(), List.of(), false, false);

        Instant september = Instant.parse("2026-09-02T00:00:00Z");
        InterpretationQuota next = new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(
                        ignored -> ZoneId.of("Asia/Seoul"), Clock.fixed(september, ZoneOffset.UTC)),
                1);
        assertThat(next.used(userId)).as("8월에 쓴 것은 9월로 넘어오지 않는다").isZero();

        new HeldInterpretations(jobs, next, queue, Runnable::run, Clock.fixed(september, ZoneOffset.UTC))
                .resume(userId, held.id());

        assertThat(next.used(userId)).as("보낸 날이 아니라 푸는 날의 한도를 깎는다").isEqualTo(1);
    }

    /** 한도가 없으면 보관함에서도 못 푼다. 풀어 봐야 곧바로 다시 붙잡히고, 그 왕복은 아무것도 알려 주지 않는다. */
    @Test
    void refusesToResumeWhileThereIsNoQuotaLeft() {
        UUID userId = UUID.randomUUID();
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);
        InterpretationJob held = limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "붙잡힌 것", List.of(), List.of(), false, false);
        HeldInterpretations heldRequests =
                new HeldInterpretations(jobs, quota, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> heldRequests.resume(userId, held.id()))
                .isInstanceOf(PlanLimitExceededException.class)
                .extracting(failure -> ((PlanLimitExceededException) failure).limit())
                .isEqualTo(PlanLimit.MONTHLY_INTERPRETATION_LIMIT);
    }

    /** 삭제는 한도와 무관하다. 마음이 바뀐 것을 못 지우게 하면 보관함이 압력이 아니라 쓰레기가 된다. */
    @Test
    void letsGoOfAHeldRequestEvenWithNoQuotaLeft() {
        UUID userId = UUID.randomUUID();
        InterpretationQuota quota = quotaOf(1);
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);
        InterpretationJob held = limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "버릴 것", List.of(), List.of(), false, false);
        HeldInterpretations heldRequests =
                new HeldInterpretations(jobs, quota, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC));

        heldRequests.discard(userId, held.id());

        assertThat(heldRequests.list(userId, null, null).content()).isEmpty();
    }

    /** 남의 보관함은 열 수 없다. 잡 id를 알아도 소유자가 아니면 없는 것과 같다. */
    @Test
    void doesNotLetSomeoneElseResumeMyHeldRequest() {
        UUID userId = UUID.randomUUID();
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quotaOf(0),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        InterpretationJob held = limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "내 것", List.of(), List.of(), false, false);
        HeldInterpretations heldRequests =
                new HeldInterpretations(jobs, quotaOf(100), queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> heldRequests.resume(UUID.randomUUID(), held.id()))
                .isInstanceOf(InterpretationJobNotFoundException.class);
    }

    /** 상한은 사람마다 따로다. 남이 다 썼다고 내 것이 막히면 안 된다. */
    @Test
    void countsEachUserSeparately() {
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quotaOf(1),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.enqueueUserSubmitted(
                UUID.randomUUID(), InterpretationEntryPoint.DIRECT, null, "남의 것", List.of(), List.of(), false, false);

        assertThatCode(() -> limited.enqueueUserSubmitted(
                        UUID.randomUUID(),
                        InterpretationEntryPoint.DIRECT,
                        null,
                        "내 것",
                        List.of(),
                        List.of(),
                        false,
                        false))
                .doesNotThrowAnyException();
    }

    /**
     * <b>연동에서 흘러들어온 것은 한도를 깎지 않는다.</b> 사용자가 누른 것이 아니기 때문이다 —
     * 단톡방에 메시지가 왔다는 이유로 한도가 줄면 앱을 열지도 않은 사람이 "다 썼다"를 만난다.
     */
    @Test
    void doesNotCountWhatFlowedInFromMessengers() {
        UUID userId = UUID.randomUUID();
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quotaOf(1),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.enqueueRoomPosts(userId, "slack", RoomJobs.bundleOrigin(), List.of(RoomJobs.post("내일 3시 회의요", NOW)));

        assertThatCode(() -> limited.enqueueUserSubmitted(
                        userId, InterpretationEntryPoint.DIRECT, null, "직접 입력", List.of(), List.of(), false, false))
                .doesNotThrowAnyException();
    }

    /** 한도를 다 써도 연동 유입은 그대로 들어온다. 사용자를 막는 것과 앱이 일하는 것은 다른 문제다. */
    @Test
    void keepsAcceptingMessengerInputAfterTheQuotaIsGone() {
        UUID userId = UUID.randomUUID();
        EnqueueInterpretation limited = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quotaOf(1),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.enqueueUserSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, "다 썼다", List.of(), List.of(), false, false);

        assertThatCode(() -> limited.enqueueRoomPosts(
                        userId, "slack", RoomJobs.bundleOrigin(), List.of(RoomJobs.post("내일 회의요", NOW))))
                .doesNotThrowAnyException();
    }

    private InterpretationQuota quotaOf(int monthlyLimit) {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                monthlyLimit);
    }
}
