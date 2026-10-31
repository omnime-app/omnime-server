package com.jaeychoi.omnime.domain.schedule.overtime;

/**
 * 근무 종료 알림의 버튼 중 앱을 열지 않고 끝나는 답(연장 기획 4-1·Q3). [했어요]·[시간 변경]은 답이 아니라 연장 입력 창으로 가서 연장을
 * 남긴다({@link RecordShiftOvertime#record}).
 */
public enum ShiftOvertimeAnswer {

    /** [안 했어요] — 연장 없이 끝. 이 근무에는 다시 묻지 않는다. */
    NONE,

    /** [예정대로 기록] — 미리 남긴 연장 예정 그대로 근무했다. 예정 값이 그대로 기록이 된다(예정과 기록은 시각으로만 가른다). */
    AS_PLANNED
}
