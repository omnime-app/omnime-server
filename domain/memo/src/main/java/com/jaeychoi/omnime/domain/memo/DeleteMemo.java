package com.jaeychoi.omnime.domain.memo;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 메모를 지운다. 한도와 무관하다 — 한도보다 많이 가진 사람이 자리를 만드는 길이 이것이다. */
@RequiredArgsConstructor
public class DeleteMemo {

    private final MemoRepository memos;

    /** 한 번에 지울 수 있는 수. 가장 큰 요금제의 메모 수와 같다 — 그보다 많이 고를 수가 없다. */
    static final int MAX_AT_ONCE = 100;

    /** @throws MemoNotFoundException 그 사람의 메모가 없다(다른 사람의 것이어도 이것이다) */
    public void delete(UUID userId, UUID memoId) {
        if (!memos.deleteByIdAndUserId(memoId, userId)) {
            throw new MemoNotFoundException(memoId);
        }
    }

    /**
     * 고른 메모를 한꺼번에 지운다. <b>이미 없는 메모는 건너뛴다</b> — 다른 기기에서 보냈거나 지워 먼저 빠진 메모 때문에 나머지를
     * 지우지 못하면, 사용자는 목록에 남은 것을 다시 골라야 한다. 남의 메모는 없는 것과 같아 지우지 않는다.
     *
     * @return 실제로 지운 수
     * @throws TooManyMemosException {@value #MAX_AT_ONCE}개보다 많이 골랐다
     */
    public int deleteAll(UUID userId, List<UUID> memoIds) {
        List<UUID> ids = memoIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.size() > MAX_AT_ONCE) {
            throw new TooManyMemosException(ids.size(), MAX_AT_ONCE);
        }
        if (ids.isEmpty()) {
            return 0;
        }
        return memos.deleteAllByIdsAndUserId(ids, userId);
    }
}
