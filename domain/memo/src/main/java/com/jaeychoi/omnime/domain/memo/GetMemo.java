package com.jaeychoi.omnime.domain.memo;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 메모 한 장. */
@RequiredArgsConstructor
public class GetMemo {

    private final MemoRepository memos;

    /** @throws MemoNotFoundException 그 사람의 메모가 없다(다른 사람의 것이어도 이것이다) */
    public Memo get(UUID userId, UUID memoId) {
        return memos.findByIdAndUserId(memoId, userId).orElseThrow(() -> new MemoNotFoundException(memoId));
    }
}
