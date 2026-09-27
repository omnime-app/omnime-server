package com.jaeychoi.omnime.domain.schedule.course;

import java.time.LocalDate;

import com.jaeychoi.omnime.support.common.DomainException;

public class CourseStopOutOfRangeException extends DomainException {

    public CourseStopOutOfRangeException(LocalDate day) {
        super("Day " + day + " is outside the itinerary");
    }
}
