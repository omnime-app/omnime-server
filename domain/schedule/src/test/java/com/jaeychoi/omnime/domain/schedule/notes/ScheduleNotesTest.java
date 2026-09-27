package com.jaeychoi.omnime.domain.schedule.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 사용자가 적은 메모는 소유자의 요금제로 막고, 캘린더 동기화로 들어온 메모는 받는다. 애플 캘린더의 긴 메모를 400으로 거절하던
 * 때는 그 일정의 동기화가 매번 같은 자리에서 멈췄다.
 */
class ScheduleNotesTest {

    private static final UUID FREE = UUID.randomUUID();
    private static final UUID PLUS = UUID.randomUUID();

    private final ScheduleNotes notes = new ScheduleNotes(Map.of(FREE, 500, PLUS, 1500)::get);

    @Test
    void refusesAUserNoteOverTheOwnersPlan() {
        assertThatThrownBy(() -> notes.accepted(FREE, "가".repeat(501), false))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.SCHEDULE_NOTES_LIMIT));
        assertThatThrownBy(() -> notes.accepted(PLUS, "가".repeat(1501), false))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    @Test
    void acceptsAUserNoteExactlyAtTheOwnersPlan() {
        assertThat(notes.accepted(FREE, "가".repeat(500), false)).hasSize(500);
        assertThat(notes.accepted(PLUS, "가".repeat(1500), false)).hasSize(1500);
    }

    /** 수정에서 {@code null}은 "그대로 두기"다. 잴 것이 없다. */
    @Test
    void leavesAMissingNoteAlone() {
        assertThat(notes.accepted(FREE, null, false)).isNull();
        assertThat(notes.accepted(FREE, null, true)).isNull();
    }

    @Test
    void acceptsASyncedNoteOverThePlanInFull() {
        String synced = "가".repeat(5_000);

        assertThat(notes.accepted(FREE, synced, true)).isEqualTo(synced);
    }

    @Test
    void cutsASyncedNoteAtTheStorageCap() {
        String synced = "가".repeat(ScheduleNotes.MAX_STORED_LENGTH + 10);

        assertThat(notes.accepted(FREE, synced, true)).hasSize(ScheduleNotes.MAX_STORED_LENGTH);
    }

    /** 자르는 자리에 이모지가 걸리면 반쪽 글자를 남기지 않는다. */
    @Test
    void doesNotLeaveHalfAnEmojiWhenCutting() {
        String synced = "가".repeat(ScheduleNotes.MAX_STORED_LENGTH - 1) + "😀" + "나";

        String capped = ScheduleNotes.capped(synced);

        assertThat(capped).hasSize(ScheduleNotes.MAX_STORED_LENGTH - 1);
        assertThat(Character.isHighSurrogate(capped.charAt(capped.length() - 1)))
                .isFalse();
    }

    @Test
    void blocksAnOverLimitNoteBeforeItGoesToTheModel() {
        assertThatThrownBy(() -> notes.requireWithinPlan(FREE, "가".repeat(501)))
                .isInstanceOf(PlanLimitExceededException.class);
        assertThatCode(() -> notes.requireWithinPlan(PLUS, "가".repeat(501))).doesNotThrowAnyException();
    }
}
