package com.jaeychoi.omnime.domain.schedule.course;

import com.jaeychoi.omnime.support.common.DomainException;

public class TooManyCourseStopsException extends DomainException {

    public TooManyCourseStopsException(int limit) {
        super("An itinerary can hold at most " + limit + " course stops");
    }
}
