package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 보내는 메모는 메모장에서 빠진다. 전부 있을 때만, 한 번에. */
class TakeMemosTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final TakeMemos takeMemos = new TakeMemos(memos, userId -> 3);

    @Test
    void takesTheChosenMemosOutOfThePad() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));
        Memo dentist = memos.put(Memo.write(USER_ID, "금요일 치과", NOW));
        Memo kept = memos.put(Memo.write(USER_ID, "남겨 둘 메모", NOW));

        List<Memo> taken = takeMemos.take(USER_ID, List.of(dinner.id(), dentist.id(), dinner.id()));

        assertThat(taken).containsExactlyInAnyOrder(dinner, dentist);
        assertThat(memos.findPage(USER_ID, null, 10)).containsExactly(kept);
    }

    /** 하나라도 메모장에 없으면(먼저 보냈거나 남의 것) 아무것도 빼지 않고 409다. 미리 보기도 같은 판정이다. */
    @Test
    void takesNothingWhenAnyMemoIsGone() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));
        Memo foreign = memos.put(Memo.write(UUID.randomUUID(), "남의 메모", NOW));

        assertThatThrownBy(() -> takeMemos.take(USER_ID, List.of(dinner.id(), foreign.id())))
                .isInstanceOf(MemoAlreadySentException.class);
        assertThatThrownBy(() -> takeMemos.peek(USER_ID, List.of(dinner.id(), UUID.randomUUID())))
                .isInstanceOf(MemoAlreadySentException.class);
        assertThat(memos.countByUserId(USER_ID)).isEqualTo(1);
    }

    /** 두 번째 보내기는 이미 빠진 메모를 본다. */
    @Test
    void refusesTheSecondSendOfTheSameMemo() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));
        takeMemos.take(USER_ID, List.of(dinner.id()));

        assertThatThrownBy(() -> takeMemos.take(USER_ID, List.of(dinner.id())))
                .isInstanceOf(MemoAlreadySentException.class);
    }

    @Test
    void peeksWithoutTakingAndRefusesMoreThanThePlanCount() {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", NOW));

        assertThat(takeMemos.peek(USER_ID, List.of(dinner.id()))).containsExactly(dinner);
        assertThat(memos.countByUserId(USER_ID)).isEqualTo(1);
        assertThatThrownBy(() -> takeMemos.peek(
                        USER_ID, List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(TooManyMemosException.class);
        assertThat(takeMemos.take(USER_ID, List.of())).isEmpty();
    }
}
