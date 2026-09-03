package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

/**
 * 규칙은 열 몇 행뿐이라 한 나라 것을 통째로 읽는다. 연도로 걸러 오지 않는 이유는, 거르는 조건이
 * {@link HolidayRule#appliesTo(int)} 하나뿐인데 그것을 SQL에도 적으면 같은 규칙이 두 곳에 살기
 * 때문이다.
 */
public interface HolidayRuleRepository {

    List<HolidayRule> findByCountry(HolidayCountry country);
}
