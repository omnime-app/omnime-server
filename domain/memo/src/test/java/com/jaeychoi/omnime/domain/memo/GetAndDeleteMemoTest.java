package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GetAndDeleteMemoTest {

    private static final Instant WRITTEN = Instant.parse("2026-09-20T03:00:00Z");

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final GetMemo getMemo = new GetMemo(memos);
    private final DeleteMemo deleteMemo = new DeleteMemo(memos);
    private final UUID userId = UUID.randomUUID();

    @Test
    void getsTheOwnersMemo() {
        Memo memo = memos.put(Memo.write(userId, "민지랑 저녁", WRITTEN));

        assertThat(getMemo.get(userId, memo.id())).isEqualTo(memo);
    }

    @Test
    void hidesAnotherUsersMemoAsNotFound() {
        Memo someoneElses = memos.put(Memo.write(UUID.randomUUID(), "남의 메모", WRITTEN));

        assertThatThrownBy(() -> getMemo.get(userId, someoneElses.id())).isInstanceOf(MemoNotFoundException.class);
        assertThatThrownBy(() -> deleteMemo.delete(userId, someoneElses.id()))
                .isInstanceOf(MemoNotFoundException.class);
        assertThat(memos.countByUserId(someoneElses.userId())).isEqualTo(1);
    }

    @Test
    void deletesTheOwnersMemoOnce() {
        Memo memo = memos.put(Memo.write(userId, "지울 메모", WRITTEN));

        deleteMemo.delete(userId, memo.id());

        assertThat(memos.findByIdAndUserId(memo.id(), userId)).isEmpty();
        assertThatThrownBy(() -> deleteMemo.delete(userId, memo.id())).isInstanceOf(MemoNotFoundException.class);
    }
}
