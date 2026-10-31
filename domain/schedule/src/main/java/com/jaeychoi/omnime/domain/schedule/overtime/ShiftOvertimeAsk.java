package com.jaeychoi.omnime.domain.schedule.overtime;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;

/**
 * 근무 종료 알림 한 통 — "오늘 ‘데이’ 근무가 종료됐어요. 연장 근무를 했나요?", 연장 예정이 있으면 "연장 예정 2시간대로 근무했나요?".
 *
 * @param scheduleId 근무 일정
 * @param userId 받는 사람
 * @param shiftName 근무 시간대 이름("데이", 모임 근무면 "오픈"). 모르면 비어 있다
 * @param planned 연장 예정. 없으면 비어 있다
 */
public record ShiftOvertimeAsk(UUID scheduleId, UUID userId, String shiftName, ShiftOvertime planned) {

    public boolean hasPlan() {
        return planned != null;
    }
}
