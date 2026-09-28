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

class WriteMemoTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00.123456789Z");
    private static final int MAX_MEMOS = 3;
    private static final int MAX_LENGTH = 10;

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final WriteMemo writeMemo = new WriteMemo(
            memos,
            new MemoText(UserLimit.fixed(MAX_LENGTH)),
            UserLimit.fixed(MAX_MEMOS),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();

    @Test
    void writesAStrippedMemoAtTheCurrentTimeCutToMicroseconds() {
        Memo memo = writeMemo.write(userId, "  목요일 저녁\n");

        assertThat(memo.text()).isEqualTo("목요일 저녁");
        assertThat(memo.userId()).isEqualTo(userId);
        assertThat(memo.writtenAt()).isEqualTo(Instant.parse("2026-09-28T03:00:00.123456Z"));
        assertThat(memo.id().version()).isEqualTo(7);
        assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(memo);
    }

    @Test
    void refusesABlankMemo() {
        assertThatThrownBy(() -> writeMemo.write(userId, " \n\t ")).isInstanceOf(BlankMemoTextException.class);
        assertThatThrownBy(() -> writeMemo.write(userId, null)).isInstanceOf(BlankMemoTextException.class);
        assertThat(memos.countByUserId(userId)).isZero();
    }

    /** 앞뒤 공백은 세지 않는다. 걷어 낸 뒤의 글이 저장되는 글이다. */
    @Test
    void countsTheLengthAfterStripping() {
        assertThat(writeMemo.write(userId, "  " + "가".repeat(MAX_LENGTH) + "  ").text())
                .hasSize(MAX_LENGTH);
    }

    /** 이모지는 UTF-16 둘로 센다 — 앱과 일정 메모가 세는 방식과 같다. */
    @Test
    void refusesTextOverThePlanLengthCountedInUtf16Units() {
        String fiveEmoji = "🙂".repeat(MAX_LENGTH / 2);
        assertThat(writeMemo.write(userId, fiveEmoji).text()).isEqualTo(fiveEmoji);

        assertThatThrownBy(() -> writeMemo.write(userId, fiveEmoji + "a"))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.MEMO_LENGTH_LIMIT));
    }

    @Test
    void refusesANewMemoOnceTheCountLimitIsReached() {
        for (int i = 0; i < MAX_MEMOS; i++) {
            writeMemo.write(userId, "메모 " + i);
        }

        assertThatThrownBy(() -> writeMemo.write(userId, "하나 더"))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> {
                    assertThat(e.limit()).isEqualTo(PlanLimit.MEMO_COUNT_LIMIT);
                    assertThat(e.getMessage()).contains(String.valueOf(MAX_MEMOS));
                });
        assertThat(memos.countByUserId(userId)).isEqualTo(MAX_MEMOS);
    }

    /** 한도는 사람마다 센다. 다른 사람의 메모는 내 자리를 차지하지 않는다. */
    @Test
    void countsTheLimitPerUser() {
        UUID someoneElse = UUID.randomUUID();
        for (int i = 0; i < MAX_MEMOS; i++) {
            writeMemo.write(someoneElse, "메모 " + i);
        }

        assertThat(writeMemo.write(userId, "내 메모").userId()).isEqualTo(userId);
    }
}
