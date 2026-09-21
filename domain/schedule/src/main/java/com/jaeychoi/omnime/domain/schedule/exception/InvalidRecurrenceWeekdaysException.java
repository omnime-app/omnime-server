package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.List;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidRecurrenceWeekdaysException extends DomainException {

    public InvalidRecurrenceWeekdaysException(List<Integer> weekdays) {
        super("Recurrence weekdays must be 1(Mon)..7(Sun): " + weekdays);
    }
}
