package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

import lombok.RequiredArgsConstructor;

/**
 * 한 해의 공휴일을 통째로 돌려준다. 달마다 나누지 않는 이유는 한 해가 몇십 건뿐이라 통째로 캐시하는
 * 편이 싸고, 달로 자르면 대체공휴일이 달을 넘어간 해에 클라이언트가 두 번 불러야 하기 때문이다.
 *
 * <p>읽기 전용이다. 공휴일을 만들거나 고치는 유스케이스는 없다 — 바깥 출처가 채우는 {@link SyncHolidays}
 * 하나뿐이고 그것도 사용자 요청 경로가 아니다.
 */
@RequiredArgsConstructor
public class ListHolidays {

    /**
     * 달력이 다룰 수 있다고 보는 범위. 그레고리력이 한반도에 들어온 해(1896)보다 뒤이고, 앱이 미리
     * 그려 볼 만한 미래보다 넉넉히 앞이다. 좁히는 것이 목적이 아니라 {@code year=0} 같은 값이 빈
     * 200으로 나가지 않게 하는 것이 목적이다.
     */
    private static final int MIN_YEAR = 1900;

    private static final int MAX_YEAR = 2100;

    private final HolidayRepository holidays;

    public List<Holiday> of(int year) {
        return of(HolidayCountry.KR, year);
    }

    public List<Holiday> of(HolidayCountry country, int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new InvalidHolidayYearException(
                    "Year must be between " + MIN_YEAR + " and " + MAX_YEAR + " but was " + year);
        }
        return holidays.findByCountryAndYear(country, year);
    }
}
