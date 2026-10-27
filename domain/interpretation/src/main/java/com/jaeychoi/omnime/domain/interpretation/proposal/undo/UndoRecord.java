package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.Instant;
import java.util.List;

/**
 * 제안으로 지운 일정을 되돌릴 기록과 기한. 반영된 취소 제안에만 있다.
 *
 * <p>{@code undoableUntil}은 <b>반영하는 순간에 정해 저장한다.</b> 설정(되돌리기 기한)을 나중에 바꿔도 이미 사용자에게
 * 보여 준 약속("7일 안에 되돌릴 수 있어요")은 그대로다. {@code revertedAt}은 되돌린 때다.
 */
public record UndoRecord(List<CancelledSchedule> cancelled, Instant undoableUntil, Instant revertedAt) {

    private static final UndoRecord NONE = new UndoRecord(List.of(), null, null);

    public UndoRecord {
        cancelled = cancelled == null ? List.of() : List.copyOf(cancelled);
    }

    /** 되돌릴 것이 없다. 취소가 아니거나, 반영 전이거나, 이 칸이 생기기 전에 반영된 제안이다. */
    public static UndoRecord none() {
        return NONE;
    }

    public static UndoRecord of(List<CancelledSchedule> cancelled, Instant undoableUntil) {
        return new UndoRecord(cancelled, undoableUntil, null);
    }

    public boolean hasCopies() {
        return !cancelled.isEmpty();
    }

    public boolean expiredAt(Instant now) {
        return undoableUntil != null && now.isAfter(undoableUntil);
    }

    public UndoRecord reverted(Instant at) {
        return new UndoRecord(cancelled, undoableUntil, at);
    }
}
