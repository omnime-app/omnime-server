package com.jaeychoi.omnime.domain.schedule.lunar;

import java.time.LocalDate;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 날이 음력 달 자료의 범위 밖이다 — 자료가 덮는 음력 해({@link #firstYear()}~{@link #lastYear()}) 안에서만 음력으로 고른다. */
public class LunarOutOfRangeException extends DomainException {

    private final int firstYear;
    private final int lastYear;

    public LunarOutOfRangeException(LocalDate solar, int firstYear, int lastYear) {
        super("Date " + solar + " is outside the lunar calendar data (lunar years " + firstYear + ".." + lastYear
                + ")");
        this.firstYear = firstYear;
        this.lastYear = lastYear;
    }

    public int firstYear() {
        return firstYear;
    }

    public int lastYear() {
        return lastYear;
    }
}
