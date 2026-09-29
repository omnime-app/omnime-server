package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

class EditMemoTest {

    private static final Instant WRITTEN = Instant.parse("2026-09-20T03:00:00Z");
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final int MAX_LENGTH = 10;

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final EditMemo editMemo =
            new EditMemo(memos, new MemoText(UserLimit.fixed(MAX_LENGTH)), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();

    /** 고친 메모는 고친 때 쓴 것으로 본다. 목록의 맨 위로 오고, 날짜 말은 고친 날을 기준으로 풀린다. */
    @Test
    void replacesTheTextAndMovesTheWrittenTimeToNow() {
        Memo memo = memos.put(Memo.write(userId, "다음 주 목요일", WRITTEN));

        Memo edited = editMemo.edit(userId, memo.id(), " 다음 주 금요일 ");

        assertThat(edited.id()).isEqualTo(memo.id());
        assertThat(edited.text()).isEqualTo("다음 주 금요일");
        assertThat(edited.writtenAt()).isEqualTo(NOW);
        assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(edited);
    }

    @Test
    void hidesAnotherUsersMemoAsNotFound() {
        Memo someoneElses = memos.put(Memo.write(UUID.randomUUID(), "남의 메모", WRITTEN));

        assertThatThrownBy(() -> editMemo.edit(userId, someoneElses.id(), "바꿔 보기"))
                .isInstanceOf(MemoNotFoundException.class);
        assertThat(memos.findByIdAndUserId(someoneElses.id(), someoneElses.userId()))
                .contains(someoneElses);
    }

    @Test
    void refusesToEditAMissingMemo() {
        assertThatThrownBy(() -> editMemo.edit(userId, UUID.randomUUID(), "없는 메모"))
                .isInstanceOf(MemoNotFoundException.class);
    }

    @Test
    void refusesBlankOrTooLongTextWithoutTouchingTheMemo() {
        Memo memo = memos.put(Memo.write(userId, "그대로", WRITTEN));

        assertThatThrownBy(() -> editMemo.edit(userId, memo.id(), "   ")).isInstanceOf(BlankMemoTextException.class);
        assertThatThrownBy(() -> editMemo.edit(userId, memo.id(), "가".repeat(MAX_LENGTH + 1)))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.MEMO_LENGTH_LIMIT));
        assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(memo);
    }

    /** 구독이 끝나 한도보다 많이 가진 사람도 가진 메모는 고칠 수 있다. 개수 한도는 새로 쓸 때만 본다. */
    @Test
    void letsAUserOverTheCountLimitEditWhatTheyHave() {
        for (int i = 0; i < 5; i++) {
            memos.put(Memo.write(userId, "메모 " + i, WRITTEN));
        }
        Memo memo = memos.put(Memo.write(userId, "고칠 메모", WRITTEN));

        assertThat(editMemo.edit(userId, memo.id(), "고친 메모").text()).isEqualTo("고친 메모");
    }
}
