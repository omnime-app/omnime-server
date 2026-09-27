package com.jaeychoi.omnime.domain.schedule.course;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class CourseStopNotFoundException extends DomainException {

    public CourseStopNotFoundException(UUID stopId) {
        super("Course stop " + stopId + " not found");
    }
}
