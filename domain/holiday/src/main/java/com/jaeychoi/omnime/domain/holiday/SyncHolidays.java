package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 바깥 출처가 아는 그 해의 공휴일을 우리 표에 반영한다. 사용자 요청 경로가 아니라 주기 작업이 부른다 —
 * 공휴일은 사용자가 손댈 수 있는 데이터가 아니므로 쓰기 API가 없다.
 *
 * <p>같은 해를 몇 번 돌려도 결과가 같다. 저장이 (나라, 날짜, 이름) 충돌에서 갱신으로 떨어지는 upsert라서다.
 */
@Slf4j
@RequiredArgsConstructor
public class SyncHolidays {

    private final HolidayCalendarSource source;
    private final HolidayRepository holidays;

    public int sync(HolidayCountry country, int year) {
        List<Holiday> fetched = source.holidaysOf(country, year);
        if (fetched.isEmpty()) {
            // 출처가 꺼져 있거나 그 해를 모른다. 지우지 않고 그냥 둔다 — 시드로 넣은 양력 고정 공휴일은
            // 출처와 무관하게 맞다.
            return 0;
        }
        int changed = holidays.upsertAll(country, fetched);
        log.info("holiday sync stored {} of {} holidays for {} {}", changed, fetched.size(), country, year);
        return changed;
    }
}
