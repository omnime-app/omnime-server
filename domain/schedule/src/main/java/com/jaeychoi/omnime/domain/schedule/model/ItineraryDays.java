package com.jaeychoi.omnime.domain.schedule.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 여정의 날들 — 첫 날부터 마지막 날까지, <b>일정의 시간대</b>로 자른다.
 *
 * <p>끝이 0시 정각이면 그 전날까지다. 하루 종일 일정은 마지막 날 다음 날 0시로 끝나므로, 그 0시를 하루로 세면
 * 여정이 하루씩 늘어난다.
 */
public record ItineraryDays(LocalDate first, LocalDate last) {

    public static ItineraryDays of(Schedule schedule) {
        LocalDate first =
                schedule.startAt().atZoneSameInstant(schedule.timezone()).toLocalDate();
        if (schedule.endAt() == null || !schedule.endAt().isAfter(schedule.startAt())) {
            return new ItineraryDays(first, first);
        }
        ZonedDateTime end = schedule.endAt().atZoneSameInstant(schedule.timezone());
        LocalDate last =
                end.toLocalTime().equals(LocalTime.MIDNIGHT) ? end.toLocalDate().minusDays(1) : end.toLocalDate();
        return new ItineraryDays(first, last.isBefore(first) ? first : last);
    }

    public boolean contains(LocalDate day) {
        return !day.isBefore(first) && !day.isAfter(last);
    }

    /**
     * {@code before}에서 이것으로 <b>통째로</b> 옮긴 날수. 첫 날과 마지막 날이 같은 만큼 움직였을 때만 옮긴 것이고, 늘리거나
     * 줄인 것은 옮긴 것이 아니라 0이다.
     */
    public long shiftedFrom(ItineraryDays before) {
        long firstShift = ChronoUnit.DAYS.between(before.first, first);
        long lastShift = ChronoUnit.DAYS.between(before.last, last);
        return firstShift == lastShift ? firstShift : 0;
    }
}
