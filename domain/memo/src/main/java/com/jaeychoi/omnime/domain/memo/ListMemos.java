package com.jaeychoi.omnime.domain.memo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 메모장 한 페이지. 쓴 시각이 늦은 것부터다 — 방금 쓰거나 고친 메모가 맨 위다.
 *
 * <p><b>총 개수는 첫 페이지에서만 센다.</b> 화면 머리의 "메모 12/30"이 그 숫자이고, 뒷 페이지에서 다시 세도 화면이 쓰는 것은
 * 처음 것뿐이다. 보관함({@code HeldInterpretations})과 같다.
 */
@RequiredArgsConstructor
public class ListMemos {

    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    private final MemoRepository memos;

    /**
     * @throws PageRequest.InvalidPageRequestException 크기가 1..50 밖이다(400)
     * @throws InvalidMemoCursorException 우리가 준 적 없는 커서다(400)
     */
    public CursorPage<Memo> list(UUID userId, String cursor, Integer size) {
        int limit = size == null ? DEFAULT_PAGE_SIZE : size;
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new PageRequest.InvalidPageRequestException(
                    "size must be between 1 and " + MAX_PAGE_SIZE + ": " + limit);
        }
        MemoCursor after = MemoCursor.decode(cursor);
        // 하나 더 읽어 다음 페이지가 있는지 본다. 개수를 또 세는 것보다 싸다.
        List<Memo> found = memos.findPage(userId, after, limit + 1);
        boolean hasNext = found.size() > limit;
        List<Memo> page = hasNext ? found.subList(0, limit) : found;
        String nextCursor = hasNext ? MemoCursor.after(page.getLast()).encode() : null;
        Optional<Long> total = after == null ? Optional.of(memos.countByUserId(userId)) : Optional.empty();
        return new CursorPage<>(page, nextCursor, hasNext, total);
    }
}
