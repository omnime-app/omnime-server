package com.jaeychoi.omnime.domain.holiday;

import java.util.Comparator;
import java.util.List;

import lombok.RequiredArgsConstructor;

/**
 * 한 해의 공휴일을 통째로 돌려준다. 달마다 나누지 않는 이유는 한 해가 몇십 건뿐이라 통째로 캐시하는
 * 편이 싸고, 달로 자르면 대체공휴일이 달을 넘어간 해에 클라이언트가 두 번 불러야 하기 때문이다.
 *
 * <p>읽기 전용이다. 공휴일을 만들거나 고치는 유스케이스는 없다 — 바깥 출처가 채우는 {@link SyncHolidays}
 * 하나뿐이고 그것도 사용자 요청 경로가 아니다.
 *
 * <p><b>표를 합치지 않는다.</b> 출처가 확인해 준 해는 저장된 것만, 아닌 해는 규칙만 본다. 둘을 합치는
 * 자리를 만들면 같은 날을 다르게 부르는 값이 두 벌 남는다 — 시드가 '3·1절'로, 출처가 '삼일절'로 넣어
 * 달력에 빨간 점이 두 개 찍힌 적이 실제로 있다.
 */
@RequiredArgsConstructor
public class ListHolidays {

    /**
     * 달력이 다룰 수 있다고 보는 범위. 그레고리력이 한반도에 들어온 해(1896)보다 뒤이고, 앱이 미리
     * 그려 볼 만한 미래보다 넉넉히 앞이다. 좁히는 것이 목적이 아니라 {@code year=0} 같은 값이 빈
     * 200으로 나가지 않게 하는 것이 목적이다.
     *
     * <p>이 범위 안이라고 답을 아는 것은 아니다. 아는 범위는 {@link HolidayCoverage}가 말한다.
     */
    private static final int MIN_YEAR = 1900;

    private static final int MAX_YEAR = 2100;

    private final HolidayRepository holidays;
    private final HolidayRuleRepository rules;
    private final HolidayYearCoverageRepository coverage;

    public HolidayCalendar of(int year) {
        return of(HolidayCountry.KR, year);
    }

    public HolidayCalendar of(HolidayCountry country, int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new InvalidHolidayYearException(
                    "Year must be between " + MIN_YEAR + " and " + MAX_YEAR + " but was " + year);
        }
        if (confirmed(country, year)) {
            return new HolidayCalendar(year, HolidayCoverage.CONFIRMED, holidays.findByCountryAndYear(country, year));
        }
        List<Holiday> fromRules = expand(country, year);
        return new HolidayCalendar(
                year, fromRules.isEmpty() ? HolidayCoverage.UNKNOWN : HolidayCoverage.PARTIAL, fromRules);
    }

    private boolean confirmed(HolidayCountry country, int year) {
        return coverage.find(country, year)
                .map(known -> known.status() == HolidayCoverageStatus.CONFIRMED)
                .orElse(false);
    }

    /**
     * 규칙이 비면 그 해는 규칙조차 모르는 해다. 하한을 따로 상수로 들고 있지 않은 이유는 그 값이
     * 규칙표 안에 이미 있기 때문이다 — 두 곳에 적으면 규칙을 더할 때 한쪽이 남는다.
     */
    private List<Holiday> expand(HolidayCountry country, int year) {
        return rules.findByCountry(country).stream()
                .filter(rule -> rule.appliesTo(year))
                .map(rule -> rule.on(year))
                .sorted(Comparator.comparing(Holiday::date))
                .toList();
    }
}
