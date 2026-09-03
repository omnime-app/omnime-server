package com.jaeychoi.omnime.infrastructure.holiday;

import com.jaeychoi.omnime.domain.holiday.HolidayCalendarSource;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayLookup;

/**
 * 서비스 키가 없을 때 올라오는 무동작 구현. 예외를 던지면 공휴일과 상관없는 기능이 함께 기동에서
 * 죽는다.
 *
 * <p><b>빈 답이 아니라 실패를 돌려준다.</b> 출처가 꺼져 있는 것은 "그 해에 공휴일이 없다"가 아니다.
 * 모름으로 적어 두면 키를 넣은 뒤에도 그 해를 다시 묻지 않아, 키를 채운 사람이 달력이 왜 그대로인지
 * 알 수 없게 된다. 이 상태에서 앱이 받는 것은 규칙표가 아는 양력 고정 공휴일까지다.
 */
final class DisabledHolidayCalendarSource implements HolidayCalendarSource {

    @Override
    public HolidayLookup holidaysOf(HolidayCountry country, int year) {
        return HolidayLookup.failed();
    }
}
