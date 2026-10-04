package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * 겹침을 잴 때 한 회차가 차지하는 시간 {@code [start, end)}. 끝 = 시작인 두 칸은 겹치지 않는다.
 *
 * <p><b>하루 종일은 그 일정 시간대의 날 전부다</b> — 첫날 0시부터 마지막 날 다음 0시까지. 마지막 날은 회차 펼치기와 같은 규칙이다: 끝이
 * 자정 정각이면 그 전날까지, 끝이 없거나 시작보다 앞서면 첫날뿐이다. 종일 일정은 끝을 적지 않아도 그날 하루라서다.
 *
 * <p>길이가 0인 일정(시각 하나를 찍어 둔 것)은 그 순간이 다른 칸 안에 있으면 겹친다 — 칸이 비었다고 빼면 "10시 통화"가 10~11시 회의와
 * 겹치지 않는 것이 된다. 겹친 분은 0이다.
 */
record ConflictSpan(OffsetDateTime start, OffsetDateTime end) {

    static ConflictSpan of(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay, ZoneId zone) {
        if (!allDay) {
            return new ConflictSpan(startAt, endAt == null || endAt.isBefore(startAt) ? startAt : endAt);
        }
        ZonedDateTime start = startAt.atZoneSameInstant(zone);
        LocalDate firstDay = start.toLocalDate();
        LocalDate dayAfterLast = firstDay.plusDays(1);
        if (endAt != null && endAt.isAfter(startAt)) {
            ZonedDateTime end = endAt.atZoneSameInstant(zone);
            dayAfterLast = end.toLocalTime().equals(LocalTime.MIDNIGHT)
                    ? end.toLocalDate()
                    : end.toLocalDate().plusDays(1);
            if (!dayAfterLast.isAfter(firstDay)) {
                dayAfterLast = firstDay.plusDays(1);
            }
        }
        return new ConflictSpan(
                firstDay.atStartOfDay(zone).toOffsetDateTime(),
                dayAfterLast.atStartOfDay(zone).toOffsetDateTime());
    }

    boolean isPoint() {
        return !end.isAfter(start);
    }

    boolean overlaps(ConflictSpan other) {
        if (isPoint() && other.isPoint()) {
            return start.isEqual(other.start);
        }
        if (isPoint()) {
            return !start.isBefore(other.start) && start.isBefore(other.end);
        }
        if (other.isPoint()) {
            return other.overlaps(this);
        }
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    /** 겹친 분. 한쪽이 순간이면 0이다. 겹치지 않으면 부르지 않는다. */
    long overlapMinutes(ConflictSpan other) {
        if (isPoint() || other.isPoint()) {
            return 0;
        }
        OffsetDateTime from = start.isAfter(other.start) ? start : other.start;
        OffsetDateTime to = end.isBefore(other.end) ? end : other.end;
        return Duration.between(from, to).toMinutes();
    }
}
