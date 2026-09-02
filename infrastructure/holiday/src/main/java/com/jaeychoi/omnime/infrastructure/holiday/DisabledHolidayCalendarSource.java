package com.jaeychoi.omnime.infrastructure.holiday;

import java.util.List;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCalendarSource;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

/**
 * 서비스 키가 없을 때 올라오는 무동작 구현. 예외를 던지면 공휴일과 상관없는 기능이 함께 기동에서
 * 죽는다 — 지금은 어느 환경에도 KASI 키가 없다.
 *
 * <p>빈 목록이 안전한 이유는 저장이 지우지 않는 upsert라서다. 이 상태에서 앱이 받는 것은 마이그레이션이
 * 심어 둔 양력 고정 공휴일까지다.
 */
final class DisabledHolidayCalendarSource implements HolidayCalendarSource {

    @Override
    public List<Holiday> holidaysOf(HolidayCountry country, int year) {
        return List.of();
    }
}
