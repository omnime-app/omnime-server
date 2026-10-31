package com.jaeychoi.omnime.domain.schedule.overtime;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * [예정대로 기록]을 눌렀는데 알림이 보여 준 예정과 지금 예정이 다르다(그사이 고쳤거나 지웠다). 서버는 본 값을 다시 맞춰 보고 다르면 받지
 * 않는다 — 끝점은 409 {@code SHIFT_OVERTIME_PLAN_CHANGED}.
 */
public class ShiftOvertimePlanChangedException extends DomainException {

    public ShiftOvertimePlanChangedException(UUID scheduleId) {
        super("Planned overtime changed since the notice: " + scheduleId);
    }
}
