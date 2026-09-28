package com.jaeychoi.omnime.domain.memo;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * 메모를 메모장에서 가져간다 — AI에 보내는 메모다. <b>보내면 메모장에서 빠진다</b>(메모장과 보관함의 역할 분리). 글은 그 요청이
 * 들고 가고, 한도에 걸려 붙잡혀도 메모장으로 돌아오지 않는다.
 *
 * <p><b>먼저 가져가고 그다음 보낸다(claim-first).</b> 고른 메모가 <b>전부</b> 메모장에 있을 때만 한 번에 빼고, 하나라도 없으면
 * 아무것도 빼지 않고 409다. 두 기기에서 같은 메모를 동시에 보내도 가져가는 쪽은 하나뿐이라 요청도 하나만 생긴다.
 *
 * <p>같은 id를 여러 번 보내면 한 번으로 친다. 한 번에 고를 수 있는 수는 요금제의 메모 수다 — 그보다 많은 메모를 가질 수 없다.
 */
@RequiredArgsConstructor
public class TakeMemos {

    private final MemoRepository memos;

    /** 한 번에 보낼 수 있는 메모 수. 가질 수 있는 메모 수와 같다 — <b>요금제마다 다르다.</b> */
    private final UserLimit maxMemos;

    /**
     * 가져갈 메모를 <b>빼지 않고</b> 읽는다. 보내기 전에 글 길이를 재는 데 쓴다.
     *
     * @throws MemoAlreadySentException 하나라도 메모장에 없다(409)
     * @throws TooManyMemosException 요금제의 메모 수보다 많이 골랐다(400)
     */
    public List<Memo> peek(UUID userId, List<UUID> memoIds) {
        List<UUID> ids = distinct(userId, memoIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Memo> found = memos.findAllByIdsAndUserId(ids, userId);
        if (found.size() != ids.size()) {
            throw new MemoAlreadySentException(ids);
        }
        return found;
    }

    /**
     * 고른 메모를 전부 메모장에서 빼고 그 사본을 돌려준다. 하나라도 없으면 아무것도 빼지 않는다.
     *
     * @throws MemoAlreadySentException 하나라도 메모장에 없다(409)
     * @throws TooManyMemosException 요금제의 메모 수보다 많이 골랐다(400)
     */
    public List<Memo> take(UUID userId, List<UUID> memoIds) {
        List<UUID> ids = distinct(userId, memoIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        return memos.takeAll(ids, userId).orElseThrow(() -> new MemoAlreadySentException(ids));
    }

    private List<UUID> distinct(UUID userId, List<UUID> memoIds) {
        if (memoIds == null || memoIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = new LinkedHashSet<>(memoIds);
        ids.remove(null);
        int limit = maxMemos.of(userId);
        if (ids.size() > limit) {
            throw new TooManyMemosException(ids.size(), limit);
        }
        return List.copyOf(ids);
    }
}
