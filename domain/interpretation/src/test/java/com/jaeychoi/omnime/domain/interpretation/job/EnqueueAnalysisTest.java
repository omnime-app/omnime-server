package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 일정 분석 요청을 잡으로 남기는 규칙 — 누른 사람의 한도를 깎고, 같은 일정을 이미 분석하고 있으면 깎지 않고 거절하고, 다 썼으면
 * 붙잡아 두고, 보관함에서 풀어도 분석 그대로다.
 */
class EnqueueAnalysisTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    @Test
    void leavesAnAnalysisJobCarryingTheScheduleAndTheNotes() {
        InterpretationQuota quota = quotaOf(10);

        InterpretationJob job = enqueue(quota).enqueueAnalysis(USER_ID, SCHEDULE_ID, "A사 견적");

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
        assertThat(job.targetScheduleId()).isEqualTo(SCHEDULE_ID);
        assertThat(job.messages().getFirst().text()).isEqualTo("A사 견적");
        assertThat(job.inputSource()).isEqualTo("text");
        assertThat(queue.enqueued()).containsExactly(job.id());
        assertThat(quota.used(USER_ID)).isEqualTo(1);
    }

    /** 메모가 없어도 분석한다 — 제목만으로도 나눌 것이 있다(2026-09-28 결정). */
    @Test
    void acceptsAScheduleWithoutNotes() {
        InterpretationJob job = enqueue(quotaOf(10)).enqueueAnalysis(USER_ID, SCHEDULE_ID, "  ");

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.messages().getFirst().text()).isNull();
    }

    /** 두 번 누른 쪽은 한도를 깎지 않는다. 다른 일정·다른 사람은 막지 않는다. */
    @Test
    void refusesASecondAnalysisOfTheSameScheduleWithoutCharging() {
        InterpretationQuota quota = quotaOf(10);
        EnqueueInterpretation enqueue = enqueue(quota);
        enqueue.enqueueAnalysis(USER_ID, SCHEDULE_ID, "메모");

        assertThatThrownBy(() -> enqueue.enqueueAnalysis(USER_ID, SCHEDULE_ID, "메모"))
                .isInstanceOf(AnalysisInProgressException.class);

        assertThat(quota.used(USER_ID)).isEqualTo(1);
        assertThat(queue.enqueued()).hasSize(1);
        enqueue.enqueueAnalysis(USER_ID, UUID.randomUUID(), "다른 일정");
        enqueue.enqueueAnalysis(UUID.randomUUID(), SCHEDULE_ID, "함께 편집하는 사람");
        assertThat(queue.enqueued()).hasSize(3);
    }

    /** 끝난 분석은 막지 않는다 — 메모를 고치고 다시 누를 수 있어야 한다. */
    @Test
    void letsTheSameScheduleBeAnalyzedAgainOnceTheLastOneFinished() {
        EnqueueInterpretation enqueue = enqueue(quotaOf(10));
        InterpretationJob first = enqueue.enqueueAnalysis(USER_ID, SCHEDULE_ID, "메모");
        jobs.claim(first.id(), NOW);
        jobs.finishNoSchedule(first.id(), InterpretationFailureReason.NOTHING_TO_CHANGE, NOW);

        InterpretationJob again = enqueue.enqueueAnalysis(USER_ID, SCHEDULE_ID, "고친 메모");

        assertThat(again.status()).isEqualTo(InterpretationJobStatus.PENDING);
    }

    /** 다 썼으면 보내기와 같이 붙잡아 둔다. 보관함에서 풀면 해석이 아니라 분석으로 돈다. */
    @Test
    void holdsWhenTheQuotaIsGoneAndResumesAsAnAnalysis() {
        InterpretationQuota none = quotaOf(0);

        InterpretationJob held = enqueue(none).enqueueAnalysis(USER_ID, SCHEDULE_ID, "메모");

        assertThat(held.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(queue.enqueued()).isEmpty();
        InterpretationJob resumed = new HeldInterpretations(
                        jobs, quotaOf(10), queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC))
                .resume(USER_ID, held.id());
        assertThat(resumed.purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
        assertThat(resumed.targetScheduleId()).isEqualTo(SCHEDULE_ID);
        assertThat(resumed.messages().getFirst().text()).isEqualTo("메모");
    }

    private EnqueueInterpretation enqueue(InterpretationQuota quota) {
        return new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private InterpretationQuota quotaOf(int monthlyLimit) {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                monthlyLimit);
    }
}
