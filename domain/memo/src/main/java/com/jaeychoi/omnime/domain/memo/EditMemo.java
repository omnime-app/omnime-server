package com.jaeychoi.omnime.domain.memo;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 메모를 고친다. 고친 시각이 새 "쓴 시각"이 된다({@link Memo}).
 *
 * <p>개수 한도는 보지 않는다. 한도보다 많이 가진 사람도 가진 메모는 고칠 수 있다. 글자 수는 지금 요금제로 잰다.
 */
@RequiredArgsConstructor
public class EditMemo {

    private final MemoRepository memos;
    private final MemoText memoText;
    private final Clock clock;

    /** @throws MemoNotFoundException 그 사람의 메모가 없다(다른 사람의 것이어도 이것이다) */
    public Memo edit(UUID userId, UUID memoId, String text) {
        String accepted = memoText.accepted(userId, text);
        return memos.update(memoId, userId, accepted, Memo.writtenAtOf(clock.instant()))
                .orElseThrow(() -> new MemoNotFoundException(memoId));
    }
}
