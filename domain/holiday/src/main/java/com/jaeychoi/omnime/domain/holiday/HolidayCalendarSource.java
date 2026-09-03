package com.jaeychoi.omnime.domain.holiday;

/**
 * 그 해의 공휴일을 알려 주는 바깥 출처. 음력 기반 공휴일(설날·추석·부처님오신날)과 그 해 국무회의로
 * 정해지는 임시공휴일, 그리고 선거일은 계산으로 알 수 없어 권위 있는 출처가 필요하다.
 *
 * <p>구현이 없거나 자격 증명이 없으면 {@link HolidayLookup#failed()}를 돌려준다. 빈 답이 아니라
 * 실패인 이유는, <b>출처가 꺼져 있는 것은 "그 해에 공휴일이 없다"가 아니기</b> 때문이다 — 그것을
 * 모름으로 적어 두면 키를 넣은 뒤에도 그 해를 다시 묻지 않는다.
 */
public interface HolidayCalendarSource {

    HolidayLookup holidaysOf(HolidayCountry country, int year);
}
