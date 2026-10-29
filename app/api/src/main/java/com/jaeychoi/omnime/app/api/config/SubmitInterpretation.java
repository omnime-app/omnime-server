package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.DuplicateInterpretationMessageException;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoAlreadySentException;
import com.jaeychoi.omnime.domain.memo.TakeMemos;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 보낸 해석 요청을 받는다 — 적은 글·사진에 <b>메모장에서 고른 메모</b>를 함께. 메모장과 해석은 서로 모르는 두 도메인이라
 * 둘을 엮는 일은 {@code app:api}의 몫이다.
 *
 * <p>순서는 이렇다.
 *
 * <ol>
 *   <li><b>이미 받은 말인지 본다.</b> 앱이 붙인 {@code clientMessageId}의 말이 있으면 그 요청을 그대로 돌려준다 — 한도도 깎지
 *       않고 메모도 빼지 않고 글 길이도 다시 재지 않는다. 응답을 못 받은 앱이 같은 말을 다시 보낸 것이다. <b>메모를 읽어 보기
 *       전에 해야 한다</b> — 첫 요청이 이미 메모를 빼 갔으므로, 뒤에 보면 다시 보낸 요청이 409 {@code MEMO_ALREADY_SENT}로
 *       끝난다. 첫 요청이 붙잡혔다면({@code HELD}) 다시 보낸 요청도 같은 요청을 받아 부르는 쪽이 같은 402를 낸다.
 *   <li><b>고른 메모를 읽어 보고</b> 하나라도 없으면 409 {@code MEMO_ALREADY_SENT}. 아무것도 빼지 않고 한도도 깎지 않는다.
 *   <li><b>글 길이를 잰다</b>(적은 글 + 메모, 요금제의 글자 수). 넘으면 402 {@code INTERPRETATION_TEXT_LIMIT} — 메모를 빼기
 *       전이다.
 *   <li><b>한도 잠금을 잡고 한 번 더 본다.</b> 같은 말을 동시에 보낸 둘은 첫 검사를 함께 지날 수 있다. 잠금이 둘을 줄 세우므로
 *       뒤에 온 쪽은 여기서 앞의 것이 남긴 요청을 받고 끝난다 — 메모를 빼러 가지 않는다.
 *   <li><b>메모를 빼고(claim-first) 요청을 남긴다.</b> 잠금부터 여기까지가 한 트랜잭션이다. 두 기기가 같은 메모를 동시에 보내면
 *       뒤에 온 쪽은 메모를 못 빼고 409로 끝나 요청은 하나만 생긴다. 요청 저장이 실패하면 트랜잭션이 되돌려져 메모는 id·글·쓴
 *       시각 그대로 메모장에 남는다 — 사용자가 적은 글을 잃지 않는다. 대기열에 싣는 것은 커밋 뒤라 실패해도 요청은 남고 복구
 *       스윕이 다시 싣는다(메모는 요청에 있다).
 *   <li><b>AI가 앞의 말을 읽는 중이면 줄을 선다.</b> 앱 안에서 보낸 말은 한 사람씩 하나씩 읽히므로, 앞의 대화 요청이 아직 돌고
 *       있으면 기다리는 묶음({@code WAITING})에 붙거나 새 묶음이 된다({@link EnqueueInterpretation#enqueueUserSubmitted}). 같은
 *       한도 잠금 안이다. 돌려주는 요청은 그 묶음이고, 같은 말을 다시 보내면 그 묶음을 다시 받는다.
 * </ol>
 *
 * <p><b>잠그는 순서는 언제나 한도 → 메모다.</b> 한도 잠금은 사람 하나에 걸리는 자문 잠금이고 메모는 행 잠금이다. 어떤 보내기는
 * 메모를 먼저 잡고 어떤 보내기는 한도를 먼저 잡으면, 같은 사람이 동시에 보낸 둘이 서로가 쥔 것을 기다리며 멈춘다(교착). 그래서
 * {@code clientMessageId}가 없는 요청도 메모를 빼기 전에 한도 잠금을 먼저 잡는다 — 저장이 같은 트랜잭션에서 그 잠금을 다시
 * 잡는 것은 막히지 않는다.
 *
 * <p><b>한도를 다 써서 붙잡혀도 메모는 빠진다.</b> 글은 붙잡아 둔 요청에 남아 보관함에서 보인다 — 메모장과 보관함의 역할
 * 분리(2026-09-28 결정). 부르는 쪽은 돌려받은 요청이 {@code HELD}면 402를 낸다.
 */
@RequiredArgsConstructor
public final class SubmitInterpretation {

    private final TakeMemos takeMemos;
    private final EnqueueInterpretation enqueueInterpretation;
    private final InterpretationTextLimit textLimit;
    private final TransactionOperations transactions;
    /** 고른 모임·일정을 이 사람이 지금 볼 수 있는가. 받을 때 거른다 — 남의 id가 요청에 실려 남지 않게. */
    private final MentionAccess mentionAccess;

    /**
     * 입력창에서 고른 것이 이 사람의 것인지. 볼 수 없으면 없는 것과 같은 404를 던진다(있는지 떠보지 못하게).
     */
    @FunctionalInterface
    public interface MentionAccess {
        void requireVisible(UUID userId, List<MessageMention> mentions);

        MentionAccess ANY = (userId, mentions) -> {};
    }

    /**
     * @param clientMessageId 앱이 이 말에 붙인 id. 없으면 같은 말을 다시 보냈는지 가리지 않는다
     * @param mentions 입력창에서 고른 모임·일정. 고르지 않았으면 비어 있다
     * @throws com.jaeychoi.omnime.domain.interpretation.job.InvalidMessageMentionException 이름표가 글과 맞지 않는다(400)
     * @throws com.jaeychoi.omnime.domain.memo.MemoAlreadySentException 고른 메모 중 하나라도 메모장에 없다(409)
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 글이 요금제의 글자 수를 넘는다(402)
     * @throws com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException 고른 일정을 볼 수 없다(404)
     * @throws com.jaeychoi.omnime.domain.team.TeamNotFoundException 고른 모임에 속해 있지 않다(404)
     */
    public InterpretationJob submit(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<UUID> memoIds,
            List<MessageMention> mentions,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        return submit(
                userId,
                entryPoint,
                clientMessageId,
                text,
                objectKeys,
                memoIds,
                mentions,
                Optional.empty(),
                acceptsStepEdits,
                acceptsRenames);
    }

    /**
     * 기기 문맥을 실은 말. 나머지는 위와 같다.
     *
     * @param device 앱이 이 말과 함께 실은 기기 문맥. 싣지 않았으면 비어 있다
     */
    public InterpretationJob submit(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<UUID> memoIds,
            List<MessageMention> mentions,
            Optional<DeviceContext> device,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        Optional<InterpretationJob> received = enqueueInterpretation.findSubmitted(userId, clientMessageId);
        if (received.isPresent()) {
            return received.get();
        }
        mentionAccess.requireVisible(userId, mentions == null ? List.of() : mentions);
        List<Memo> peeked;
        try {
            peeked = takeMemos.peek(userId, memoIds);
        } catch (MemoAlreadySentException gone) {
            // 같은 말을 동시에 보낸 앞의 요청이 위의 검사와 여기 사이에 메모를 빼 가고 커밋했을 수 있다. 그러면 메모가 없는
            // 것이 아니라 이미 받은 말이다.
            return enqueueInterpretation.findSubmitted(userId, clientMessageId).orElseThrow(() -> gone);
        }
        textLimit.require(userId, entryPoint, text, notesOf(peeked));
        try {
            return transactions.execute(status -> {
                Optional<InterpretationJob> raced = enqueueInterpretation.beginSubmission(userId, clientMessageId);
                if (raced.isPresent()) {
                    return raced.get();
                }
                List<WrittenNote> memos = notesOf(takeMemos.take(userId, memoIds));
                // 읽어 본 뒤 빼기 전에 다른 기기가 메모를 고쳤을 수 있다. 뺀 글로 다시 잰다 — 넘으면 되돌려져 메모는 그대로다.
                textLimit.require(userId, entryPoint, text, memos);
                return enqueueInterpretation.enqueueUserSubmitted(
                        userId,
                        entryPoint,
                        clientMessageId,
                        text,
                        objectKeys,
                        memos,
                        mentions,
                        device,
                        acceptsStepEdits,
                        acceptsRenames);
            });
        } catch (DuplicateInterpretationMessageException duplicate) {
            // 잠금 안에서 보고 왔는데도 유니크 인덱스가 막았다. 트랜잭션은 되돌려졌고(뺀 메모도 돌아갔다) 먼저 들어간 요청이 있다.
            return enqueueInterpretation.findSubmitted(userId, clientMessageId).orElseThrow(() -> duplicate);
        }
    }

    private static List<WrittenNote> notesOf(List<Memo> memos) {
        return memos.stream()
                .map(memo -> new WrittenNote(memo.text(), memo.writtenAt()))
                .toList();
    }
}
