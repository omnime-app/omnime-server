package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.TakeMemos;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 보낸 해석 요청을 받는다 — 적은 글·사진에 <b>메모장에서 고른 메모</b>를 함께. 메모장과 해석은 서로 모르는 두 도메인이라
 * 둘을 엮는 일은 {@code app:api}의 몫이다.
 *
 * <p>순서는 이렇다.
 *
 * <ol>
 *   <li><b>고른 메모를 읽어 보고</b> 하나라도 없으면 409 {@code MEMO_ALREADY_SENT}. 아무것도 빼지 않고 한도도 깎지 않는다.
 *   <li><b>글 길이를 잰다</b>(적은 글 + 메모, 요금제의 글자 수). 넘으면 402 {@code INTERPRETATION_TEXT_LIMIT} — 메모를 빼기
 *       전이다.
 *   <li><b>메모를 빼고(claim-first) 요청을 남긴다.</b> 둘은 한 트랜잭션이다. 두 기기가 같은 메모를 동시에 보내면 뒤에 온 쪽은
 *       메모를 못 빼고 409로 끝나 요청은 하나만 생긴다. 요청 저장이 실패하면 트랜잭션이 되돌려져 메모는 id·글·쓴 시각 그대로
 *       메모장에 남는다 — 사용자가 적은 글을 잃지 않는다. 대기열에 싣는 것은 커밋 뒤라 실패해도 요청은 남고 복구 스윕이 다시
 *       싣는다(메모는 요청에 있다).
 * </ol>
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

    /**
     * @throws com.jaeychoi.omnime.domain.memo.MemoAlreadySentException 고른 메모 중 하나라도 메모장에 없다(409)
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 글이 요금제의 글자 수를 넘는다(402)
     */
    public InterpretationJob submit(
            UUID userId,
            InterpretationEntryPoint entryPoint,
            String text,
            List<String> objectKeys,
            List<UUID> memoIds,
            boolean acceptsStepEdits,
            boolean acceptsRenames) {
        textLimit.require(userId, entryPoint, text, notesOf(takeMemos.peek(userId, memoIds)));
        return transactions.execute(status -> {
            List<WrittenNote> memos = notesOf(takeMemos.take(userId, memoIds));
            // 읽어 본 뒤 빼기 전에 다른 기기가 메모를 고쳤을 수 있다. 뺀 글로 다시 잰다 — 넘으면 되돌려져 메모는 그대로다.
            textLimit.require(userId, entryPoint, text, memos);
            return enqueueInterpretation.enqueueUserSubmitted(
                    userId, entryPoint, text, objectKeys, memos, acceptsStepEdits, acceptsRenames);
        });
    }

    private static List<WrittenNote> notesOf(List<Memo> memos) {
        return memos.stream()
                .map(memo -> new WrittenNote(memo.text(), memo.writtenAt()))
                .toList();
    }
}
