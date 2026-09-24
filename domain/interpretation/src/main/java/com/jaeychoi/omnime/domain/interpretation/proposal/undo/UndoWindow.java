package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * 제안으로 지운 일정을 되돌릴 수 있는 기한(설정 {@code undo-window}, 기본 7일). 반영하는 자리가 이것으로
 * {@link UndoRecord#undoableUntil}을 정한다.
 */
public record UndoWindow(Duration length, Clock clock) {

    public UndoWindow {
        if (length == null || length.isNegative() || clock == null) {
            throw new IllegalArgumentException("undo window needs a non-negative length and a clock");
        }
    }

    public Instant now() {
        return clock.instant();
    }

    /** 지금 반영하면 언제까지 되돌릴 수 있는지. */
    public Instant untilFromNow() {
        return now().plus(length);
    }
}
