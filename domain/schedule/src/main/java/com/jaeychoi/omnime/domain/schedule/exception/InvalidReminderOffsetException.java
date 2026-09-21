package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 알림 오프셋(분 단위)이 비었거나 다룰 수 있는 범위를 벗어난 경우다.
 *
 * <p>음수는 <b>시작 뒤</b>를 뜻하며 하루까지 받는다 — 하루 종일 일정이 그날 몇 시에 알릴지를
 * 그 부호로 담는다.
 */
public class InvalidReminderOffsetException extends DomainException {

    public InvalidReminderOffsetException(Integer minutesBefore) {
        super("Reminder minutesBefore is out of range: " + minutesBefore);
    }
}
