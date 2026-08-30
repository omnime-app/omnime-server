package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 알림 오프셋(분 단위)이 음수인 경우다. */
public class InvalidReminderOffsetException extends DomainException {

    public InvalidReminderOffsetException(Integer minutesBefore) {
        super("Reminder minutesBefore must not be negative: " + minutesBefore);
    }
}
