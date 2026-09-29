package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 보관함이 상한의 <b>구멍</b>이 되지 않는지를 본다. 붙잡아 두는 것이 거절보다 친절한 대신, 쌓아 둔
 * 것이 다음 달에 한꺼번에 풀리면 결제로 밀어야 할 자리에 그대로 구멍이 뚫린다.
 *
 * <p>그래서 규칙이 둘이다 — 붙잡힌 것은 아무것도 깎지 않고, 깎는 것은 <b>푸는 날</b>이다.
 */
class HeldInterpretationBoundaryTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant AUGUST = seoul(2026, 8, 20);
    private static final Instant SEPTEMBER = seoul(2026, 9, 2);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /**
     * <b>한 건씩만 풀린다.</b> 새 달의 한도가 3이면 쌓아 둔 5건 중 3건만 나가고 나머지는 붙잡힌 채
     * 남아야 한다. 여기가 열리면 한 달을 참은 사람이 다음 달 한도를 무한히 넘겨 쓴다.
     */
    @Test
    void releasesHeldRequestsOneAtATimeUntilTheNewQuotaRunsOut() {
        List<InterpretationJob> stockpiled = holdInAugust(5, 0);
        InterpretationQuota september = quotaAt(SEPTEMBER, 3);
        HeldInterpretations heldRequests = heldAt(SEPTEMBER, september);

        for (int index = 0; index < 3; index++) {
            heldRequests.resume(USER_ID, stockpiled.get(index).id());
            assertThat(september.used(USER_ID)).as("풀 때마다 한 칸씩만 줄어든다").isEqualTo(index + 1);
        }

        assertThatThrownBy(() -> heldRequests.resume(USER_ID, stockpiled.get(3).id()))
                .as("새 달의 한도를 다 쓰면 나머지는 못 푼다")
                .isInstanceOf(PlanLimitExceededException.class);
        assertThat(heldRequests.list(USER_ID, null, null).content())
                .as("못 푼 것은 보관함에 그대로 남는다")
                .hasSize(2);
    }

    /**
     * <b>깎는 시각은 보낸 날이 아니라 푸는 날이다.</b> 만든 시각으로 세면 다음 달에 푼 요청이 지난달
     * 자리에 앉아 이번 달 한도를 하나도 깎지 않는다.
     */
    @Test
    void chargesTheResumedRequestToTheInstantItWasResumed() {
        InterpretationJob held = holdInAugust(1, 0).get(0);

        InterpretationJob resumed = heldAt(SEPTEMBER, quotaAt(SEPTEMBER, 60)).resume(USER_ID, held.id());

        assertThat(resumed.chargedAt()).as("푸는 그 순간이 깎인 시각이다").isEqualTo(SEPTEMBER);
        assertThat(resumed.createdAt()).as("보낸 시각은 그대로 남는다").isEqualTo(AUGUST);
        assertThat(resumed.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(resumed.attempts()).as("아직 한 번도 돌지 않았다").isZero();
        assertThat(queue.enqueued()).as("이제야 큐에 실린다").contains(resumed.id());
    }

    /**
     * 12월에 붙잡힌 것을 <b>1월 1일 자정 정각</b>에 푼다. 구간이 열리는 그 순간이 다음 구간에 속하고,
     * 12월과 1월이 해까지 다르다 — 경계 계산이 어긋나면 여기서 두 번 세어지거나 어디에도 안 세어진다.
     */
    @Test
    void chargesAResumeAtTheResetInstantToTheNewYearsFirstPeriod() {
        Instant december = seoul(2026, 12, 20);
        Instant newYear = seoul(2027, 1, 1);
        InterpretationQuota decemberQuota = quotaAt(december, 1);
        EnqueueInterpretation enqueue = enqueueAt(december, decemberQuota);
        enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "12월에 쓴 것", List.of(), List.of(), false, false);
        InterpretationJob held = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "12월에 붙잡힌 것", List.of(), List.of(), false, false);
        assertThat(decemberQuota.resetsAt(USER_ID)).isEqualTo(newYear);

        InterpretationQuota januaryQuota = quotaAt(newYear, 1);
        InterpretationJob resumed = heldAt(newYear, januaryQuota).resume(USER_ID, held.id());

        assertThat(resumed.chargedAt()).as("깎인 시각은 푼 순간, 곧 새해 첫 순간이다").isEqualTo(newYear);
        assertThat(januaryQuota.used(USER_ID)).as("초기화 정각에 푼 것은 새해 첫 구간의 것이다").isEqualTo(1);
        assertThat(januaryQuota.hasRemaining(USER_ID))
                .as("새 구간의 한 칸을 그 자리에서 쓴다 — 쌓아 둔 보류가 한 달치를 우회하지 못한다")
                .isFalse();
    }

    /** 같은 잡을 두 번 풀 수는 없다. 열리면 한 건으로 두 칸이 아니라 두 번의 해석이 나간다. */
    @Test
    void refusesToResumeTheSameJobTwice() {
        InterpretationJob held = holdInAugust(1, 0).get(0);
        InterpretationQuota september = quotaAt(SEPTEMBER, 60);
        HeldInterpretations heldRequests = heldAt(SEPTEMBER, september);
        heldRequests.resume(USER_ID, held.id());

        assertThatThrownBy(() -> heldRequests.resume(USER_ID, held.id()))
                .as("이미 푼 것은 보관함에 없는 것과 같다")
                .isInstanceOf(InterpretationJobNotFoundException.class);
        assertThat(september.used(USER_ID)).as("두 번 눌러도 깎이는 것은 한 칸이다").isEqualTo(1);
    }

    /** 남의 보관함은 지울 수도 없다. 잡 id를 알아도 소유자가 아니면 없는 것과 같다. */
    @Test
    void doesNotLetSomeoneElseDiscardMyHeldRequest() {
        InterpretationJob held = holdInAugust(1, 0).get(0);
        HeldInterpretations heldRequests = heldAt(SEPTEMBER, quotaAt(SEPTEMBER, 60));

        heldRequests.discard(UUID.randomUUID(), held.id());

        assertThat(heldRequests.list(USER_ID, null, null).content())
                .as("남이 부른 삭제는 내 것에 닿지 않는다")
                .hasSize(1);
    }

    /** 이미 돌기 시작한 잡을 여기서 지우면 워커가 없는 것을 집는다. 그래서 붙잡힌 것만 지운다. */
    @Test
    void ignoresDiscardingAJobThatIsNoLongerHeld() {
        InterpretationJob held = holdInAugust(1, 0).get(0);
        HeldInterpretations heldRequests = heldAt(SEPTEMBER, quotaAt(SEPTEMBER, 60));
        heldRequests.resume(USER_ID, held.id());

        heldRequests.discard(USER_ID, held.id());

        assertThat(jobs.findById(held.id())).as("풀린 잡은 삭제 요청으로 사라지지 않는다").isPresent();
    }

    /**
     * <b>버려도 한도가 돌아오지 않는다.</b> 붙잡힌 것은 애초에 아무것도 깎지 않았기 때문이다 —
     * 여기서 사용량이 줄면 보류를 만들었다 지우는 것으로 상한을 지울 수 있다.
     */
    @Test
    void doesNotHandBackQuotaWhenAHeldRequestIsDiscarded() {
        List<InterpretationJob> held = holdInAugust(2, 1);
        InterpretationQuota august = quotaAt(AUGUST, 1);
        HeldInterpretations heldRequests = heldAt(AUGUST, august);

        heldRequests.discard(USER_ID, held.get(0).id());

        assertThat(august.used(USER_ID)).as("사용량은 그대로다").isEqualTo(1);
        assertThat(august.hasRemaining(USER_ID)).as("버렸다고 다시 열리지 않는다").isFalse();
    }

    /** 아무리 쌓여도 사용량은 상한 그대로다. 여기가 새면 사용량 화면이 65 / 60을 보여준다. */
    @Test
    void neverLetsAPileOfHeldRequestsShowUpAsUsage() {
        holdInAugust(20, 1);
        InterpretationQuota august = quotaAt(AUGUST, 1);

        assertThat(august.used(USER_ID)).as("붙잡힌 20건은 한 칸도 깎지 않는다").isEqualTo(1);
        assertThat(jobs.findHeldPage(USER_ID, null, 100)).hasSize(20);
    }

    /** 삭제는 한도와 무관하다. 상한이 0이어도, 다 썼어도 언제나 지울 수 있다. */
    @Test
    void alwaysAllowsDiscardingEvenWithNoQuotaAtAll() {
        InterpretationJob held = holdInAugust(1, 0).get(0);
        HeldInterpretations heldRequests = heldAt(AUGUST, quotaAt(AUGUST, 0));

        assertThatCode(() -> heldRequests.discard(USER_ID, held.id())).doesNotThrowAnyException();
        assertThat(heldRequests.list(USER_ID, null, null).content()).isEmpty();
    }

    /**
     * 시간 예산은 <b>푸는 순간부터</b> 다시 잰다.
     *
     * <p>한때 이 자리가 깨져 있었다. 예산을 만든 때로 쟀는데 {@code resumed}는 만든 때를 그대로
     * 두므로, 8월에 붙잡힌 요청을 9월에 풀면 그 잡은 태어난 지 한 달이 지난 채로 큐에 실리고 다음
     * 스윕이 곧바로 {@code TIMED_OUT}으로 고정했다 — 사용자는 한도 한 칸을 쓰고 실패만 받았다.
     *
     * <p>고친 자리는 스윕이 아니라 예산의 기준이다. 사용자가 겪는 것은 잡이 언제 만들어졌는지가
     * 아니라 자기가 얼마나 기다렸는지다.
     */
    @Test
    void doesNotLetTheSweepExpireARequestTheMomentItIsResumed() {
        InterpretationJob held = holdInAugust(1, 0).get(0);
        InterpretationJob resumed = heldAt(SEPTEMBER, quotaAt(SEPTEMBER, 60)).resume(USER_ID, held.id());

        Instant justAfter = SEPTEMBER.plusSeconds(60);
        new SweepInterpretationJobs(
                        jobs,
                        queue,
                        new ArrayList<InterpretationEvent>()::add,
                        Duration.ofSeconds(30),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(30),
                        3,
                        100,
                        Clock.fixed(justAfter, ZoneOffset.UTC),
                        new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(justAfter, ZoneOffset.UTC)))
                .sweep();

        assertThat(jobs.findById(resumed.id()).orElseThrow().status())
                .as("방금 푼 요청을 시간 초과로 죽이면 사용자는 한 칸만 잃는다")
                .isEqualTo(InterpretationJobStatus.PENDING);
    }

    /**
     * 8월에 상한을 {@code charged}만큼 쓰고 {@code held}건을 붙잡아 둔다. 돌려주는 것은 붙잡힌 잡을
     * 만든 순서대로 담은 목록이다.
     */
    private List<InterpretationJob> holdInAugust(int held, int charged) {
        EnqueueInterpretation enqueue = enqueueAt(AUGUST, quotaAt(AUGUST, charged));
        List<InterpretationJob> stockpiled = new ArrayList<>();
        for (int index = 0; index < charged + held; index++) {
            InterpretationJob job = enqueue.enqueueUserSubmitted(
                    USER_ID, InterpretationEntryPoint.DIRECT, null, "8월 " + index, List.of(), List.of(), false, false);
            if (job.status() == InterpretationJobStatus.HELD) {
                stockpiled.add(job);
            }
        }
        return stockpiled;
    }

    private EnqueueInterpretation enqueueAt(Instant now, InterpretationQuota quota) {
        return new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private HeldInterpretations heldAt(Instant now, InterpretationQuota quota) {
        return new HeldInterpretations(jobs, quota, queue, Runnable::run, Clock.fixed(now, ZoneOffset.UTC));
    }

    private InterpretationQuota quotaAt(Instant now, int monthlyLimit) {
        return new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(userId -> SEOUL, Clock.fixed(now, ZoneOffset.UTC)), monthlyLimit);
    }

    private static Instant seoul(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(SEOUL).toInstant();
    }
}
