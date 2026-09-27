package com.jaeychoi.omnime.domain.schedule.course;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class NotItineraryScheduleException extends DomainException {

    public NotItineraryScheduleException(UUID scheduleId) {
        super("Schedule " + scheduleId + " is not an itinerary");
    }
}
