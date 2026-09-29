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
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;

/** 메모를 함께 보낸 잡. 메모는 메모장으로 돌아가지 않으므로 잡이 가는 곳마다 따라가야 한다. */
class InterpretationJobMemosTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final WrittenNote OLDER = new WrittenNote("내일 민지랑 저녁", Instant.parse("2026-08-20T04:05:00Z"));
    private static final WrittenNote NEWER = new WrittenNote("금요일 치과", Instant.parse("2026-08-25T01:00:00Z"));

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /** 글 없이 메모만 보내도 된다. 메모는 적은 차례로 든다. */
    @Test
    void acceptsMemosWithoutTextAndKeepsThemOldestFirst() {
        InterpretationJob job = submitted("", List.of(NEWER, OLDER));

        assertThat(job.messages().getFirst().memos()).containsExactly(OLDER, NEWER);
        assertThat(job.inputSource()).isEqualTo("text");
    }

    @Test
    void refusesARequestWithNoTextNoPhotoAndNoMemo() {
        assertThatThrownBy(() -> submitted(" ", List.of())).isInstanceOf(InterpretationInputRequiredException.class);
    }

    /** 붙잡아 둬도, 보관함에서 풀어도, 다시 보내도 메모는 잡에 남는다 — 메모장에는 더 이상 없다. */
    @Test
    void carriesTheMemosThroughHoldResumeAndRetry() {
        InterpretationJob held = submitted("3시에", List.of(OLDER)).held();
        InterpretationJob resumed = held.resumed(NOW);
        InterpretationJob retry = InterpretationJob.retryOf(resumed, "3시에", NOW);

        assertThat(held.messages().getFirst().memos()).containsExactly(OLDER);
        assertThat(resumed.messages().getFirst().memos()).containsExactly(OLDER);
        assertThat(retry.messages().getFirst().memos()).containsExactly(OLDER);
    }

    /** 메모만 보낸 요청도 다시 보낼 수 있다. 덧붙인 한 줄만 글이 된다. */
    @Test
    void retriesAMemoOnlyRequest() {
        InterpretationJob original = submitted("", List.of(OLDER));

        InterpretationJob retry = InterpretationJob.retryOf(original, null, NOW);

        assertThat(retry.messages().getFirst().memos()).containsExactly(OLDER);
    }

    /** 한도를 다 써서 붙잡아 둔 요청도 메모를 든다. 보관함이 그 글을 보여 준다. */
    @Test
    void holdsTheMemosWhenTheQuotaIsSpent() {
        EnqueueInterpretation enqueue = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                new InterpretationQuota(
                        jobs,
                        new CalendarMonthQuotaPeriods(
                                userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                        0),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));

        InterpretationJob job = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "", List.of(), List.of(OLDER), false, false);

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(jobs.findByIdAndUserId(job.id(), USER_ID)
                        .orElseThrow()
                        .messages()
                        .getFirst()
                        .memos())
                .containsExactly(OLDER);
        assertThat(queue.enqueued()).isEmpty();
    }

    private static InterpretationJob submitted(String text, List<WrittenNote> memos) {
        return InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), memos, NOW, null),
                false,
                false);
    }
}
