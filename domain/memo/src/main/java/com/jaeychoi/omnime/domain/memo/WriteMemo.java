package com.jaeychoi.omnime.domain.memo;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * 메모를 새로 쓴다.
 *
 * <p><b>개수 한도는 여기서만 본다.</b> 이미 한도보다 많이 가진 사람(구독이 끝난 Plus 사용자)의 메모는 그대로 두고 읽기·고치기·
 * 지우기도 막지 않는다 — 새로 쓰는 것만 막는다. 기다린다고 풀리지 않으므로 할 일은 메모를 지우거나 구독하는 것이다.
 */
@RequiredArgsConstructor
public class WriteMemo {

    private final MemoRepository memos;
    private final MemoText memoText;

    /** 한 사람이 가질 수 있는 메모 수. <b>요금제마다 다르다.</b> */
    private final UserLimit maxMemos;

    private final Clock clock;

    /**
     * 쓰기 전에 같은 규칙(글·길이·개수)만 본다 — AI가 [메모에 넣기] 카드를 내밀기 전에 묻는다. 쓸 때 개수를 저장과 한 번에 다시 센다.
     *
     * @throws BlankMemoTextException 글이 비어 있다
     * @throws PlanLimitExceededException 글이 길거나({@code MEMO_LENGTH_LIMIT}) 자리가 없다({@code MEMO_COUNT_LIMIT})
     */
    public void check(UUID userId, String text) {
        memoText.accepted(userId, text);
        int limit = maxMemos.of(userId);
        if (memos.countByUserId(userId) >= limit) {
            throw new PlanLimitExceededException(PlanLimit.MEMO_COUNT_LIMIT, "메모는 %d개까지 남길 수 있어요.".formatted(limit));
        }
    }

    /**
     * @throws BlankMemoTextException 글이 비어 있다(400)
     * @throws PlanLimitExceededException 글이 길거나({@code MEMO_LENGTH_LIMIT}) 자리가 없다({@code MEMO_COUNT_LIMIT}), 402
     */
    public Memo write(UUID userId, String text) {
        Memo memo = Memo.write(userId, memoText.accepted(userId, text), clock.instant());
        int limit = maxMemos.of(userId);
        return memos.saveIfWithinLimit(memo, limit)
                .orElseThrow(() -> new PlanLimitExceededException(
                        PlanLimit.MEMO_COUNT_LIMIT, "메모는 %d개까지 남길 수 있어요.".formatted(limit)));
    }
}
