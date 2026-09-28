package com.jaeychoi.omnime.domain.memo;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 메모를 지운다. 한도와 무관하다 — 한도보다 많이 가진 사람이 자리를 만드는 길이 이것이다. */
@RequiredArgsConstructor
public class DeleteMemo {

    private final MemoRepository memos;

    /** @throws MemoNotFoundException 그 사람의 메모가 없다(다른 사람의 것이어도 이것이다) */
    public void delete(UUID userId, UUID memoId) {
        if (!memos.deleteByIdAndUserId(memoId, userId)) {
            throw new MemoNotFoundException(memoId);
        }
    }
}
