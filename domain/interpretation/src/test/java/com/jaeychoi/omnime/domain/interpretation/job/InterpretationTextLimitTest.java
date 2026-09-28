package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 적은 글과 고른 메모를 합쳐 UTF-16 단위로 잰다. 음성으로 받아쓴 글은 앱이 따로 막으므로 세지 않는다. */
class InterpretationTextLimitTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant WRITTEN = Instant.parse("2026-09-20T04:05:00Z");

    private final InterpretationTextLimit limit = new InterpretationTextLimit(userId -> 10);

    @Test
    void countsTheTypedTextAndEveryMemoTogether() {
        assertThatCode(() -> limit.require(
                        USER_ID, InterpretationEntryPoint.DIRECT, "가".repeat(4), memos("나".repeat(3), "다".repeat(3))))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> limit.require(
                        USER_ID, InterpretationEntryPoint.DIRECT, "가".repeat(5), memos("나".repeat(3), "다".repeat(3))))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, refused -> {
                    org.assertj.core.api.Assertions.assertThat(refused.limit())
                            .isEqualTo(PlanLimit.INTERPRETATION_TEXT_LIMIT);
                    org.assertj.core.api.Assertions.assertThat(refused.getMessage())
                            .isEqualTo("한 번에 10자까지 보낼 수 있어요.");
                });
    }

    /** 이모지 하나는 UTF-16 두 칸이다. 앱과 같은 셈이다. */
    @Test
    void countsInUtf16Units() {
        assertThatThrownBy(() -> limit.require(USER_ID, InterpretationEntryPoint.DIRECT, "🍝".repeat(6), List.of()))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    /** 음성의 받아쓴 글은 세지 않지만 함께 고른 메모는 센다. */
    @Test
    void leavesVoiceTextToTheAppButStillCountsMemos() {
        assertThatCode(() -> limit.require(USER_ID, InterpretationEntryPoint.VOICE, "가".repeat(50), List.of()))
                .doesNotThrowAnyException();
        assertThatThrownBy(() ->
                        limit.require(USER_ID, InterpretationEntryPoint.VOICE, "가".repeat(50), memos("나".repeat(11))))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    private static List<WrittenNote> memos(String... texts) {
        return java.util.Arrays.stream(texts)
                .map(text -> new WrittenNote(text, WRITTEN))
                .toList();
    }
}
