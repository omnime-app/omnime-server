package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 회차 하나를 고친 뒤의 모습 — "이 회차만" 요청의 응답 재료.
 *
 * @param originalDate 회차의 원래 날짜(키)
 * @param occurrence 이 회차의 지금 모습(예외 반영). 지운 회차면 빈 값이다
 * @param override 이 회차의 예외. 원래대로면 빈 값이다
 */
public record OccurrenceState(
        Schedule schedule,
        LocalDate originalDate,
        Optional<ScheduleOccurrence> occurrence,
        Optional<OccurrenceOverride> override) {

    public static OccurrenceState of(ScheduleOccurrenceOverrides.Written written, LocalDate date, ZoneId zone) {
        return new OccurrenceState(
                written.schedule(),
                date,
                ScheduleOccurrences.of(written.schedule(), zone, written.overrides())
                        .occurrenceOn(date),
                written.overrides().on(date));
    }

    /** 이 회차가 지워졌는가. */
    public boolean cancelled() {
        return override.map(OccurrenceOverride::cancelled).orElse(false);
    }
}
