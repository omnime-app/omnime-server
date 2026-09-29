package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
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

    /** 다른 기기에서 먼저 보냈거나 지운 메모 때문에 나머지를 못 지우면 목록에 남은 것을 다시 골라야 한다. */
    @Test
    void deletesTheChosenMemosAndSkipsOnesAlreadyGone() {
        Memo first = memos.put(Memo.write(userId, "하나", WRITTEN));
        Memo second = memos.put(Memo.write(userId, "둘", WRITTEN));
        Memo kept = memos.put(Memo.write(userId, "남길 것", WRITTEN));
        Memo someoneElses = memos.put(Memo.write(UUID.randomUUID(), "남의 메모", WRITTEN));

        int deleted = deleteMemo.deleteAll(
                userId, List.of(first.id(), second.id(), second.id(), UUID.randomUUID(), someoneElses.id()));

        assertThat(deleted).isEqualTo(2);
        assertThat(memos.findByIdAndUserId(kept.id(), userId)).contains(kept);
        assertThat(memos.countByUserId(someoneElses.userId())).isEqualTo(1);
    }

    @Test
    void refusesMoreThanAHundredAtOnce() {
        List<UUID> tooMany = Collections.nCopies(DeleteMemo.MAX_AT_ONCE + 1, 0).stream()
                .map(ignored -> UUID.randomUUID())
                .toList();

        assertThatThrownBy(() -> deleteMemo.deleteAll(userId, tooMany)).isInstanceOf(TooManyMemosException.class);
        assertThat(deleteMemo.deleteAll(userId, List.of())).isZero();
    }
}
