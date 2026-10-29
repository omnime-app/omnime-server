package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;
import com.jaeychoi.omnime.domain.roster.RosterHolidays;

import lombok.RequiredArgsConstructor;

/**
 * 근무표의 공휴일을 공휴일 모듈로 채운다(대한민국). 공휴일 모듈이 그 해를 모르면(규칙도 출처도 없는 해) 그 해의 공휴일은 비어
 * 근무표에서 평일·주말 그대로 보인다.
 */
@RequiredArgsConstructor
final class CalendarRosterHolidays implements RosterHolidays {

    private final ListHolidays listHolidays;

    @Override
    public Set<LocalDate> between(LocalDate from, LocalDate to) {
        Set<LocalDate> dates = new HashSet<>();
        for (int year = from.getYear(); year <= to.getYear(); year++) {
            listHolidays.of(year).holidays().stream()
                    .map(Holiday::date)
                    .filter(date -> !date.isBefore(from) && !date.isAfter(to))
                    .forEach(dates::add);
        }
        return dates;
    }
}
