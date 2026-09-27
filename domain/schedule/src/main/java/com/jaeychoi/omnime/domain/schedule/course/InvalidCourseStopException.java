package com.jaeychoi.omnime.domain.schedule.course;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidCourseStopException extends DomainException {

    public InvalidCourseStopException(String reason) {
        super("Invalid course stop: " + reason);
    }
}
