package com.jaeychoi.omnime.domain.schedule.lunar;

import java.time.LocalDate;

/**
 * 음력 달 하나 — 자료 파일의 한 줄이다. 그 달 1일이 양력 며칠인지와 날 수(29·30)를 든다.
 *
 * @param year 음력 해
 * @param month 음력 달(1~12)
 * @param leap 윤달인가
 * @param solarStart 그 달 1일의 양력 날
 * @param days 그 달의 날 수(29·30)
 */
public record LunarMonth(int year, int month, boolean leap, LocalDate solarStart, int days) {

    public LunarMonth {
        if (month < 1 || month > 12 || days < 29 || days > 30 || solarStart == null) {
            throw new IllegalArgumentException("not a lunar month: " + year + "-" + month + " " + days + " days");
        }
    }

    /** 이 달의 마지막 날 다음 날(양력). */
    public LocalDate solarEnd() {
        return solarStart.plusDays(days);
    }

    public boolean contains(LocalDate solar) {
        return !solar.isBefore(solarStart) && solar.isBefore(solarEnd());
    }

    /** 이 달의 {@code day}일(양력). 이 달에 없는 날(30일)은 이 달의 마지막 날이다. */
    public LocalDate dayOf(int day) {
        return solarStart.plusDays(Math.min(day, days) - 1L);
    }
}
