package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 답할 다시 묻기가 없다(409) — 기다리는 것이 없거나(이미 답함·닫힘) 그 회차의 것이 없다. 일정 주인에게는 늘 없다. */
public class TeamScheduleReconfirmNotPendingException extends DomainException {

    public TeamScheduleReconfirmNotPendingException(UUID scheduleId, LocalDate occurrenceDate) {
        super("no pending reconfirmation on schedule " + scheduleId
                + (occurrenceDate == null ? " for the series" : " for occurrence " + occurrenceDate));
    }
}
