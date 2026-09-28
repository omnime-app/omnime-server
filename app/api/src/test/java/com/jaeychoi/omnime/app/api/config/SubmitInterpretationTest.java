package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.RecordingInterpretationJobQueue;
import com.jaeychoi.omnime.domain.memo.InMemoryMemoRepository;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoAlreadySentException;
import com.jaeychoi.omnime.domain.memo.TakeMemos;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 메모를 골라 AI에 보내는 순서 — 읽어 보고, 길이를 재고, 빼고, 남긴다. 트랜잭션으로 되돌리는 것은 실제 Postgres에서 따로 본다
 * ({@code MemoInterpretationE2ETest}).
 */
class SubmitInterpretationTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    @Test
    void takesTheMemosOutOfThePadAndHandsThemToTheRequestOldestFirst() {
        Memo newer = memos.put(Memo.write(USER_ID, "금요일 치과", Instant.parse("2026-09-25T01:00:00Z")));
        Memo older = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", Instant.parse("2026-09-20T04:05:00Z")));
        Memo kept = memos.put(Memo.write(USER_ID, "남겨 둘 메모", NOW));

        InterpretationJob job = send(submitting(1000, 60), "3시에", List.of(newer.id(), older.id()));

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.inputText()).isEqualTo("3시에");
        assertThat(job.inputMemos())
                .containsExactly(
                        new WrittenNote("내일 민지랑 저녁", older.writtenAt()), new WrittenNote("금요일 치과", newer.writtenAt()));
        assertThat(memos.findPage(USER_ID, null, 10)).containsExactly(kept);
        assertThat(queue.enqueued()).containsExactly(job.id());
    }

    /** 하나라도 메모장에 없으면 아무것도 빼지 않고, 요청도 남기지 않는다 — 한도를 깎지 않는다. */
    @Test
    void refusesWithoutTakingOrChargingWhenAMemoWasAlreadySent() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));

        assertThatThrownBy(() -> send(submitting(1000, 60), "", List.of(dinner.id(), UUID.randomUUID())))
                .isInstanceOf(MemoAlreadySentException.class);

        assertThat(memos.countByUserId(USER_ID)).isEqualTo(1);
        assertThat(jobs.countChargedWithin(USER_ID, NOW.minusSeconds(86_400), NOW.plusSeconds(86_400)))
                .isZero();
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 적은 글과 메모를 합쳐 잰다. 넘으면 메모를 빼기 전에 402다. */
    @Test
    void measuresTheTypedTextAndMemosTogetherBeforeTakingAnything() {
        Memo dinner = memos.put(Memo.write(USER_ID, "가".repeat(6), NOW));

        assertThatThrownBy(() -> send(submitting(10, 60), "나".repeat(5), List.of(dinner.id())))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, refused -> assertThat(refused.limit())
                        .isEqualTo(PlanLimit.INTERPRETATION_TEXT_LIMIT));

        assertThat(memos.findByIdAndUserId(dinner.id(), USER_ID)).contains(dinner);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 메모 없이 적은 글만 보내도 같은 한도다. 음성으로 받아쓴 글은 앱이 따로 막으므로 세지 않는다. */
    @Test
    void appliesTheLimitToTypedTextButNotToVoice() {
        SubmitInterpretation submit = submitting(10, 60);

        assertThatThrownBy(() -> send(submit, "가".repeat(11), List.of()))
                .isInstanceOf(PlanLimitExceededException.class);
        InterpretationJob voice = submit.submit(
                USER_ID, InterpretationEntryPoint.VOICE, "가".repeat(11), List.of(), List.of(), false, false);

        assertThat(voice.status()).isEqualTo(InterpretationJobStatus.PENDING);
    }

    /** 한도를 다 써서 붙잡혀도 메모는 빠진다. 글은 붙잡아 둔 요청에 남아 보관함에서 보인다. */
    @Test
    void stillTakesTheMemosWhenTheRequestIsHeld() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));

        InterpretationJob job = send(submitting(1000, 0), null, List.of(dinner.id()));

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(job.inputMemos()).containsExactly(new WrittenNote("내일 민지랑 저녁", dinner.writtenAt()));
        assertThat(memos.countByUserId(USER_ID)).isZero();
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 같은 메모를 두 번 보내면 두 번째는 409다. 요청은 하나뿐이다. */
    @Test
    void refusesTheSecondSendOfTheSameMemo() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));
        SubmitInterpretation submit = submitting(1000, 60);
        send(submit, "", List.of(dinner.id()));

        assertThatThrownBy(() -> send(submit, "", List.of(dinner.id()))).isInstanceOf(MemoAlreadySentException.class);
        assertThat(queue.enqueued()).hasSize(1);
    }

    private static InterpretationJob send(SubmitInterpretation submit, String text, List<UUID> memoIds) {
        return submit.submit(USER_ID, InterpretationEntryPoint.DIRECT, text, List.of(), memoIds, false, false);
    }

    private SubmitInterpretation submitting(int maxTextLength, int monthlyLimit) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        InterpretationQuota quota = new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), clock), monthlyLimit);
        return new SubmitInterpretation(
                new TakeMemos(memos, userId -> 30),
                new EnqueueInterpretation(jobs, queue, Runnable::run, quota, clock),
                new InterpretationTextLimit(userId -> maxTextLength),
                TransactionOperations.withoutTransaction());
    }
}
