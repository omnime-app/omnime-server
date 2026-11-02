package com.jaeychoi.omnime.domain.schedule.lunar;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 사용자가 음력으로 고른 일정의 음력 날 — 음력 곁 줄({@code schedule_lunar_dates}) 하나다. 해는 적지 않는다(시작 시각에서 나온다). 일정의
 * {@code startAt}은 첫 회차의 실제 양력 시각 그대로이고, 매월·매년 반복이면 회차 엔진이 이 값으로 음력을 따라 돈다(설계 3-2·4절).
 *
 * <p>회차 규칙(서버·앱 한 벌, 사례표 {@code api/fixtures/lunar-occurrence-cases.json}):
 *
 * <ul>
 *   <li>매년 — 해마다 같은 음력 달·날. 윤달로 시작했으면 그해에 그 윤달이 있으면 윤달, 없으면 같은 달 평달(Q1 ①).
 *   <li>매월 — 음력 달마다 같은 날. 윤달도 한 달로 센다(Q2 ①).
 *   <li>그 달에 없는 날(30일)은 그 달의 마지막 날(29일).
 *   <li>자료 범위 밖의 해에는 회차가 없다.
 * </ul>
 *
 * @param calendar 어느 나라 음력인가
 * @param month 음력 달(1~12)
 * @param day 음력 일(1~30)
 * @param leap 윤달인가
 */
public record ScheduleLunar(LunarCalendarKind calendar, int month, int day, boolean leap) {

    public ScheduleLunar {
        if (calendar == null) {
            throw new LunarCalendarUnsupportedException(null);
        }
        if (month < 1 || month > 12 || day < 1 || day > 30) {
            throw new IllegalArgumentException("not a lunar month/day: " + month + "/" + day);
        }
    }

    /**
     * 그 양력 날의 음력 날 그대로.
     *
     * @throws LunarOutOfRangeException 자료 범위 밖이다
     */
    public static ScheduleLunar on(LunarCalendarKind calendar, LocalDate solar) {
        LunarCalendar table = calendar.table();
        LunarDate date = table.lunarOf(solar)
                .orElseThrow(() -> new LunarOutOfRangeException(solar, table.firstYear(), table.lastYear()));
        return new ScheduleLunar(calendar, date.month(), date.day(), date.leap());
    }

    /**
     * 시작 날(일정 시간대)이 정확히 이 음력 날인지 본다 — 앱이 자료로 셈한 양력 날을 서버가 같은 자료로 다시 셈한다(서버는 앱을 믿지 않는다).
     *
     * @throws LunarOutOfRangeException 자료 범위 밖이다
     * @throws LunarDateMismatchException 그 날은 다른 음력 날이다
     */
    public ScheduleLunar requireOn(LocalDate solar) {
        LunarCalendar table = calendar.table();
        LunarDate actual = table.lunarOf(solar)
                .orElseThrow(() -> new LunarOutOfRangeException(solar, table.firstYear(), table.lastYear()));
        if (actual.month() != month || actual.day() != day || actual.leap() != leap) {
            throw new LunarDateMismatchException(solar, this, actual);
        }
        return this;
    }

    /**
     * 시작 날(일정 시간대)이 이 음력 날의 회차 자리인지 본다 — 앱·AI가 셈한 양력 날을 서버가 같은 자료로 다시 셈한다. 반복의 규칙으로 본다
     * ({@link #landsOn}): 매년은 윤달이 없는 해의 평달·없는 30일의 마지막 날에서 시작해도 되고(윤6월로 고른 기일이 올해는 6월에 온다), 매월은 그
     * 달의 없는 30일이면 마지막 날, 그 밖은 정확히 그 음력 날이다.
     *
     * @throws LunarOutOfRangeException 자료 범위 밖이다
     * @throws LunarDateMismatchException 그 날은 이 음력 날의 회차 자리가 아니다
     */
    public ScheduleLunar requireStartOn(LocalDate solar, ScheduleRecurrence recurrence) {
        LunarCalendar table = calendar.table();
        LunarDate actual = table.lunarOf(solar)
                .orElseThrow(() -> new LunarOutOfRangeException(solar, table.firstYear(), table.lastYear()));
        if (!landsOn(solar, recurrence)) {
            throw new LunarDateMismatchException(solar, this, actual);
        }
        return this;
    }

    /**
     * 그 양력 날에서 시작하는 그 반복의 음력 날 — 이 음력 날이 그 날의 회차 자리면 이것(매월은 그 날의 음력 달로 옮긴 것), 아니면 그 날의 음력 날
     * 그대로다. 사람이 말한 음력 날("음력 윤6월 30일")을 실제 첫 회차에 맞출 때 쓴다: 매년은 말한 그대로(윤달·30일은 엔진이 옮긴다), 한 번뿐인
     * 일정은 그 날 정확히(올해 윤달이 없으면 평달, 30일이 없으면 29일), 매월은 그 날의 달. 날을 옮긴 뒤면 새 날을 따른다({@code LunarEdit}의
     * 그대로 두기와 같다).
     *
     * @throws LunarOutOfRangeException 자료 범위 밖이다
     */
    public ScheduleLunar fittedTo(LocalDate solar, ScheduleRecurrence recurrence) {
        ScheduleLunar candidate = continuingFrom(solar, recurrence);
        return candidate.landsOn(solar, recurrence) ? candidate : on(calendar, solar);
    }

    /**
     * 그 날({@code today})부터 처음 오는 이 음력 날(양력) — 해마다 도는 규칙 그대로다: 윤달로 말했으면 그해에 그 윤달이 있을 때 윤달, 없으면 같은
     * 달 평달이고, 그 달에 없는 30일은 마지막 날이다. 자료 범위 밖으로 넘어가면 비어 있다.
     */
    public Optional<LocalDate> nextOnOrAfter(LocalDate today) {
        Optional<Integer> year = lunarYearOf(today);
        if (year.isEmpty()) {
            return Optional.empty();
        }
        for (int lunarYear = year.get(); lunarYear <= year.get() + 1; lunarYear++) {
            Optional<LocalDate> date = yearlyIn(lunarYear);
            if (date.isPresent() && !date.get().isBefore(today)) {
                return date;
            }
        }
        return Optional.empty();
    }

    /**
     * 그 날({@code today})부터 처음 오는 음력 {@code day}일의 음력 날 — 달을 말하지 않은 "매달 음력 1일"의 첫 회차다. 그 달에 없는 30일은 마지막
     * 날이다. 자료 범위 밖으로 넘어가면 비어 있다. 양력 날은 {@link #nextOnOrAfter}로 읽는다(같은 날이다).
     */
    public static Optional<ScheduleLunar> nextDayOnOrAfter(LunarCalendarKind calendar, int day, LocalDate today) {
        LunarCalendar table = calendar.table();
        Optional<LunarMonth> containing = table.monthContaining(today);
        if (containing.isEmpty()) {
            return Optional.empty();
        }
        List<LunarMonth> months = table.months();
        for (int i = months.indexOf(containing.get()); i < months.size() && i >= 0; i++) {
            LunarMonth month = months.get(i);
            if (!month.dayOf(day).isBefore(today)) {
                return Optional.of(new ScheduleLunar(calendar, month.month(), day, month.leap()));
            }
        }
        return Optional.empty();
    }

    /**
     * 이 음력 날이 그 양력 날에 떨어지는가 — 그 반복의 규칙으로. 매년은 윤달이 없는 해의 평달·없는 30일의 마지막 날까지, 매월은 같은 음력
     * 달(윤달 여부까지)의 그 날(없는 30일은 마지막 날), 그 밖은 정확히 그 음력 날이다. 계열을 쪼갠 새 계열처럼 옮겨 맞춘 날에서 시작한 일정도
     * 제 음력 날로 읽는다. 자료 범위 밖이면 거짓이다.
     */
    public boolean landsOn(LocalDate solar, ScheduleRecurrence recurrence) {
        if (recurrence == ScheduleRecurrence.YEARLY) {
            return yearlyOn(solar);
        }
        Optional<LunarMonth> containing = calendar.table().monthContaining(solar);
        if (containing.isEmpty()
                || containing.get().month() != month
                || containing.get().leap() != leap) {
            return false;
        }
        LocalDate target = recurrence == ScheduleRecurrence.MONTHLY
                ? containing.get().dayOf(day)
                : containing.get().solarStart().plusDays(day - 1L);
        return target.equals(solar);
    }

    /**
     * 계열을 그 회차에서 쪼갠 새 계열의 음력 날. 매년은 그대로다(옮겨 맞춘 해에서 시작해도 고른 날을 지킨다). 매월은 그 회차의 음력 달로
     * 옮기고 날은 고른 날 그대로다(30일을 고른 계열이 29일에 떨어진 회차에서 쪼개도 30일을 지킨다).
     */
    public ScheduleLunar continuingFrom(LocalDate solar, ScheduleRecurrence recurrence) {
        if (recurrence != ScheduleRecurrence.MONTHLY) {
            return this;
        }
        return calendar.table()
                .monthContaining(solar)
                .map(containing -> new ScheduleLunar(calendar, containing.month(), day, containing.leap()))
                .orElse(this);
    }

    /** 매년 회차가 그 양력 날에 있는가. 자료 범위 밖이면 거짓이다(그 해 회차는 없다). */
    public boolean yearlyOn(LocalDate solar) {
        LunarCalendar table = calendar.table();
        Optional<LunarMonth> containing = table.monthContaining(solar);
        if (containing.isEmpty()) {
            table.warnOutOfRangeOnce(solar);
            return false;
        }
        return monthIn(containing.get().year())
                .map(target -> target.dayOf(day).equals(solar))
                .orElse(false);
    }

    /** 매월 회차가 그 양력 날에 있는가 — 그 날을 품은 음력 달(윤달 포함)의 같은 날. 자료 범위 밖이면 거짓이다. */
    public boolean monthlyOn(LocalDate solar) {
        LunarCalendar table = calendar.table();
        Optional<LunarMonth> containing = table.monthContaining(solar);
        if (containing.isEmpty()) {
            table.warnOutOfRangeOnce(solar);
            return false;
        }
        return containing.get().dayOf(day).equals(solar);
    }

    /** 그 음력 해의 매년 회차(양력). 자료 범위 밖이면 비어 있다. */
    public Optional<LocalDate> yearlyIn(int lunarYear) {
        return monthIn(lunarYear).map(target -> target.dayOf(day));
    }

    /** 그 양력 날이 속한 음력 해. 자료 범위 밖이면 비어 있다. */
    public Optional<Integer> lunarYearOf(LocalDate solar) {
        return calendar.table().monthContaining(solar).map(LunarMonth::year);
    }

    /** 자료가 덮는 첫 음력 해. */
    public int firstYear() {
        return calendar.table().firstYear();
    }

    /** 그 해에 이 일정이 도는 음력 달 — 윤달로 골랐어도 그해에 윤달이 없으면 같은 달 평달이다. */
    private Optional<LunarMonth> monthIn(int lunarYear) {
        LunarCalendar table = calendar.table();
        if (leap) {
            Optional<LunarMonth> leapMonth = table.month(lunarYear, month, true);
            if (leapMonth.isPresent()) {
                return leapMonth;
            }
        }
        return table.month(lunarYear, month, false);
    }

    /** 로그·예외에 싣는 모양(예: {@code KOREAN leap 6-20}). 사용자 글이 아니다. */
    public String describe() {
        return calendar + " " + (leap ? "leap " : "") + month + "-" + day;
    }
}
