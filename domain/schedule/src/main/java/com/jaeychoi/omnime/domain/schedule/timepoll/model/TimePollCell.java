package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 칠한 칸 하나. 시간대 투표({@link TimePollUnit#TIME})는 30분 칸의 시작 시각, 하루 종일 투표({@link TimePollUnit#DAY})는 그날이다.
 * 둘 중 하나만 있다.
 */
public record TimePollCell(Instant slotStart, LocalDate day) {

    public TimePollCell {
        if ((slotStart == null) == (day == null)) {
            throw new IllegalArgumentException("a cell is either a slot or a day");
        }
    }

    public static TimePollCell slot(Instant slotStart) {
        return new TimePollCell(slotStart, null);
    }

    public static TimePollCell day(LocalDate day) {
        return new TimePollCell(null, day);
    }
}
