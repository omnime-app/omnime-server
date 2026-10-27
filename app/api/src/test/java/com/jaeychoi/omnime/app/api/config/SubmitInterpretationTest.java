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

    private final SubmitInterpretation.MentionAccess mentionAccess = SubmitInterpretation.MentionAccess.ANY;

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
        assertThat(job.messages().getFirst().text()).isEqualTo("3시에");
        assertThat(job.messages().getFirst().memos())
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
                USER_ID,
                InterpretationEntryPoint.VOICE,
                null,
                "가".repeat(11),
                List.of(),
                List.of(),
                List.of(),
                false,
                false);

        assertThat(voice.status()).isEqualTo(InterpretationJobStatus.PENDING);
    }

    /** 한도를 다 써서 붙잡혀도 메모는 빠진다. 글은 붙잡아 둔 요청에 남아 보관함에서 보인다. */
    @Test
    void stillTakesTheMemosWhenTheRequestIsHeld() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));

        InterpretationJob job = send(submitting(1000, 0), null, List.of(dinner.id()));

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(job.messages().getFirst().memos()).containsExactly(new WrittenNote("내일 민지랑 저녁", dinner.writtenAt()));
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

    /**
     * 응답을 못 받은 앱이 같은 말을 같은 id로 다시 보냈다. 첫 요청이 이미 메모를 빼 갔지만 409가 아니라 <b>같은 요청</b>이고,
     * 한도를 다시 깎지도 대기열에 다시 싣지도 않는다. 글 길이도 다시 재지 않는다.
     */
    @Test
    void returnsTheSameRequestWhenTheSameMessageIsSentAgain() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));
        SubmitInterpretation submit = submitting(1000, 60);
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob first = send(submit, clientMessageId, "3시에", List.of(dinner.id()));

        InterpretationJob again = send(submitting(1, 60), clientMessageId, "3시에", List.of(dinner.id()));

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(jobs.countChargedWithin(USER_ID, NOW.minusSeconds(86_400), NOW.plusSeconds(86_400)))
                .isEqualTo(1);
        assertThat(queue.enqueued()).containsExactly(first.id());
        assertThat(first.messages().getFirst().clientMessageId()).isEqualTo(clientMessageId);
    }

    /** 첫 요청이 한도에 걸려 붙잡혔다면 다시 보낸 것도 그 붙잡힌 요청이다 — 부르는 쪽이 같은 402를 낸다. */
    @Test
    void returnsTheHeldRequestWhenAHeldMessageIsSentAgain() {
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob first = send(submitting(1000, 0), clientMessageId, "3시에", List.of());

        InterpretationJob again = send(submitting(1000, 60), clientMessageId, "3시에", List.of());

        assertThat(first.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.status()).isEqualTo(InterpretationJobStatus.HELD);
    }

    /** 다른 사람이 같은 id를 써도 남의 요청을 돌려받지 않는다. id는 사람마다 유일하다. */
    @Test
    void doesNotReturnAnotherUsersRequestForTheSameId() {
        UUID clientMessageId = UUID.randomUUID();
        SubmitInterpretation submit = submitting(1000, 60);
        InterpretationJob stranger = submit.submit(
                UUID.randomUUID(),
                InterpretationEntryPoint.DIRECT,
                clientMessageId,
                "남의 말",
                List.of(),
                List.of(),
                List.of(),
                false,
                false);

        InterpretationJob mine = send(submit, clientMessageId, "내 말", List.of());

        assertThat(mine.id()).isNotEqualTo(stranger.id());
    }

    /**
     * 앞의 말을 읽는 동안 보낸 말은 기다리는 묶음에 붙는다. 응답을 못 받은 앱이 그 말을 같은 id로 다시 보내면 <b>그 묶음</b>을
     * 돌려받는다 — 말이 두 번 붙지 않고, 한도도 다시 깎지 않고, 이미 빠진 메모 때문에 409가 나지도 않는다.
     */
    @Test
    void resendingAMessageGatheredIntoAWaitingBundleReturnsThatBundle() {
        SubmitInterpretation submit = submitting(1000, 60);
        send(submit, "내일 3시 회의", List.of());
        InterpretationJob bundle = send(submit, "장소는", List.of());
        Memo place = memos.put(Memo.write(USER_ID, "강남역 2번 출구", NOW));
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob gathered = send(submit, clientMessageId, "여기서", List.of(place.id()));

        InterpretationJob again = send(submit, clientMessageId, "여기서", List.of(place.id()));

        assertThat(gathered.id()).isEqualTo(bundle.id());
        assertThat(again.id()).isEqualTo(bundle.id());
        assertThat(again.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(again.messages()).hasSize(2);
        assertThat(again.messages().getLast().memos()).containsExactly(new WrittenNote("강남역 2번 출구", NOW));
        assertThat(jobs.countChargedWithin(USER_ID, NOW.minusSeconds(86_400), NOW.plusSeconds(86_400)))
                .as("요청 하나와 묶음 하나")
                .isEqualTo(2);
        assertThat(queue.enqueued()).hasSize(1);
    }

    /** 묶음은 한 요청이라 요금제 글자 수를 함께 쓴다. 넘치는 말은 402가 아니라 새 묶음이 된다. */
    @Test
    void startsANewBundleInsteadOfRefusingWhenTheBundleWouldBeTooLong() {
        SubmitInterpretation submit = submitting(10, 60);
        send(submit, "첫 요청", List.of());
        InterpretationJob bundle = send(submit, "여섯글자다요", List.of());

        InterpretationJob next = send(submit, "다섯글자요", List.of());

        assertThat(next.id()).isNotEqualTo(bundle.id());
        assertThat(next.status()).isEqualTo(InterpretationJobStatus.WAITING);
    }

    private static InterpretationJob send(SubmitInterpretation submit, String text, List<UUID> memoIds) {
        return send(submit, null, text, memoIds);
    }

    private static InterpretationJob send(
            SubmitInterpretation submit, UUID clientMessageId, String text, List<UUID> memoIds) {
        return submit.submit(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                clientMessageId,
                text,
                List.of(),
                memoIds,
                List.of(),
                false,
                false);
    }

    private SubmitInterpretation submitting(int maxTextLength, int monthlyLimit) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        InterpretationQuota quota = new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), clock), monthlyLimit);
        // 운영과 같이 한 요청의 글자 수와 묶음의 글자 수를 같은 한도로 잰다.
        InterpretationTextLimit textLimit = new InterpretationTextLimit(userId -> maxTextLength);
        return new SubmitInterpretation(
                new TakeMemos(memos, userId -> 30),
                new EnqueueInterpretation(jobs, queue, Runnable::run, quota, textLimit, clock),
                textLimit,
                TransactionOperations.withoutTransaction(),
                mentionAccess);
    }
}
