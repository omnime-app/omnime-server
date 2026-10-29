package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.Instant;
import java.util.List;

/**
 * 제안을 되돌릴 기록과 기한. 반영된 취소(지운 일정)와 반영된 하위 작업 고치기({@code steps}, 2026-10-29)에만 있다.
 *
 * <p>{@code undoableUntil}은 <b>반영하는 순간에 정해 저장한다.</b> 설정(되돌리기 기한)을 나중에 바꿔도 이미 사용자에게
 * 보여 준 약속("7일 안에 되돌릴 수 있어요")은 그대로다. {@code revertedAt}은 되돌린 때다.
 */
public record UndoRecord(
        List<CancelledSchedule> cancelled, StepsUndo steps, Instant undoableUntil, Instant revertedAt) {

    private static final UndoRecord NONE = new UndoRecord(List.of(), null, null, null);

    public UndoRecord {
        cancelled = cancelled == null ? List.of() : List.copyOf(cancelled);
    }

    /** 되돌릴 것이 없다. 되돌릴 수 있는 조치가 아니거나, 반영 전이거나, 이 칸이 생기기 전에 반영된 제안이다. */
    public static UndoRecord none() {
        return NONE;
    }

    public static UndoRecord of(List<CancelledSchedule> cancelled, Instant undoableUntil) {
        return new UndoRecord(cancelled, null, undoableUntil, null);
    }

    /** 고친 하위 작업을 되돌릴 기록. */
    public static UndoRecord ofSteps(StepsUndo steps, Instant undoableUntil) {
        return new UndoRecord(List.of(), steps, undoableUntil, null);
    }

    public boolean hasCopies() {
        return !cancelled.isEmpty();
    }

    public boolean hasSteps() {
        return steps != null;
    }

    public boolean expiredAt(Instant now) {
        return undoableUntil != null && now.isAfter(undoableUntil);
    }

    public UndoRecord reverted(Instant at) {
        return new UndoRecord(cancelled, steps, undoableUntil, at);
    }
}
