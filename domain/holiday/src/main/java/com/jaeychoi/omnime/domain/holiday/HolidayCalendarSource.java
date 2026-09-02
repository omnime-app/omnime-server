package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

/**
 * 그 해의 공휴일을 알려 주는 바깥 출처. 음력 기반 공휴일(설날·추석·부처님오신날)과 그 해 국무회의로
 * 정해지는 임시공휴일은 계산으로 알 수 없어 권위 있는 출처가 필요하다.
 *
 * <p>구현이 없거나 자격 증명이 없으면 <b>빈 목록</b>을 돌려준다. 저장이 upsert라서 빈 목록은 아무 일도
 * 하지 않는 것과 같고, 그러면 호출자가 "출처가 꺼져 있는가"를 따로 묻지 않아도 된다.
 */
public interface HolidayCalendarSource {

    List<Holiday> holidaysOf(HolidayCountry country, int year);
}
