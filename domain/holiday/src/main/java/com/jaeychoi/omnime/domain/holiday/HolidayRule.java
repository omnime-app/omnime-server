package com.jaeychoi.omnime.domain.holiday;

import java.time.LocalDate;

/**
 * 양력 고정 공휴일의 규칙. 한 행이 여러 해를 덮으므로, 해마다 같은 여덟 줄을 다시 저장하지 않는다.
 *
 * <p><b>유효 구간이 이 타입의 핵심이다.</b> "연도가 달라져도 안 바뀌는 공휴일"이 실은 바뀐다 —
 * 식목일은 2006년에 빠졌고, 제헌절은 2008년에 빠졌다가 2026년에 돌아왔고, 한글날은 1991~2012년에
 * 공휴일이 아니었다. 구간 없이 (월, 일)만 들고 있으면 과거 달력이 자신 있게 거짓말을 한다.
 *
 * <p>음력 기반은 이 타입으로 표현하지 않는다. 규칙(음 1/1, 음 8/15, 음 4/8)은 안정적이지만 양력
 * 환산을 우리가 하면 안 되므로, 적어 두어도 날짜를 만들 수 없는 규칙이 된다.
 */
public record HolidayRule(String name, int month, int day, int fromYear, Integer toYear) {

    public HolidayRule {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Holiday rule name must not be blank");
        }
        if (toYear != null && toYear < fromYear) {
            throw new IllegalArgumentException("Holiday rule must not end before it starts: " + name);
        }
        name = name.strip();
    }

    /** {@code toYear}가 없으면 아직 유효하다. */
    public boolean appliesTo(int year) {
        return year >= fromYear && (toYear == null || year <= toYear);
    }

    /**
     * 그 해의 날짜를 만든다. 2월 29일 같은 규칙이 들어오면 {@link LocalDate}가 평년에 예외를 던지는데,
     * 그것이 옳은 실패다 — 조용히 28일로 당기면 달력이 틀린 날을 빨갛게 칠한다.
     */
    public Holiday on(int year) {
        return new Holiday(LocalDate.of(year, month, day), name, false);
    }
}
