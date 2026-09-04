package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 알림 오프셋(분 단위)이 비었거나 음수이거나 상한을 넘은 경우다. */
public class InvalidReminderOffsetException extends DomainException {

    public InvalidReminderOffsetException(Integer minutesBefore) {
        super("Reminder minutesBefore is out of range: " + minutesBefore);
    }
}
