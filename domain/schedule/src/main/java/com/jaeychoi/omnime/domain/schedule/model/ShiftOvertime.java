package com.jaeychoi.omnime.domain.schedule.model;

import com.jaeychoi.omnime.domain.schedule.overtime.InvalidShiftOvertimeException;

/**
 * 근무의 연장(연장 기획 2026-10-31) — 개인 근무와 모임 근무 모두. 시각이 아니라 <b>길이</b>만 남긴다 — 근무가 끝나는 시각(조기 출근이면
 * 시작 시각)에서 이어 그리는 것은 앱이다. 남긴 사람만 보는 기록이라 근무 일정 + 사람 단위로 따로 둔다({@code ShiftOvertimes}).
 * 외부 캘린더 반영·합계는 다음 일이다.
 *
 * @param minutes 분 단위 길이(1~720)
 * @param side 근무 끝 뒤({@link Side#AFTER}) 또는 시작 전({@link Side#BEFORE})
 * @param note 한 줄 메모(선택, 200자까지)
 */
public record ShiftOvertime(int minutes, Side side, String note) {

    public static final int MIN_MINUTES = 1;
    public static final int MAX_MINUTES = 12 * 60;
    public static final int MAX_NOTE_LENGTH = 200;

    public enum Side {
        BEFORE,
        AFTER
    }

    /** 근무 끝 뒤로 이어지는 길이(분). 조기 출근(BEFORE)이면 0 — 근무 끝 시각이 늦춰지지 않는다. */
    public int minutesAfterEnd() {
        return side == Side.AFTER ? minutes : 0;
    }

    public ShiftOvertime {
        if (minutes < MIN_MINUTES || minutes > MAX_MINUTES) {
            throw new InvalidShiftOvertimeException("overtime must be 1-720 minutes");
        }
        if (side == null) {
            throw new InvalidShiftOvertimeException("overtime needs a side");
        }
        note = note == null || note.isBlank() ? null : note.strip();
        if (note != null && note.codePointCount(0, note.length()) > MAX_NOTE_LENGTH) {
            throw new InvalidShiftOvertimeException("overtime note must be at most 200 characters");
        }
    }
}
