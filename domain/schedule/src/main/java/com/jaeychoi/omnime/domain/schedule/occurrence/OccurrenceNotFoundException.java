package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 날짜가 지금 규칙의 회차 시작일이 아니다. 매월 31일 계열의 9월 회차 키는 9월 30일이다. */
public class OccurrenceNotFoundException extends DomainException {

    public OccurrenceNotFoundException(UUID scheduleId, LocalDate date) {
        super("No occurrence of schedule " + scheduleId + " starts on " + date);
    }
}
