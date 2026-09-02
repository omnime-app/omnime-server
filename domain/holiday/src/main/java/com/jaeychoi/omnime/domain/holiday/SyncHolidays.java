package com.jaeychoi.omnime.domain.holiday;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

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
        List<Holiday> perDate = oneRowPerDate(fetched);
        int changed = holidays.upsertAll(country, perDate);
        log.info("holiday sync stored {} rows from {} entries for {} {}", changed, fetched.size(), country, year);
        return changed;
    }

    /**
     * 한 날짜에 한 건으로 줄인다. <b>표가 아니라 여기서 푸는 문제다</b> — 출처는 한 날짜를 여러 줄로
     * 주지만 달력이 그리는 것은 하루 한 칸이고, 표의 키에 이름을 넣어 여러 줄을 허용하면 같은 공휴일을
     * 다르게 부르는 것까지 따로 쌓인다.
     *
     * <p>들어온 순서를 지킨다. 출처가 날짜순으로 주므로 그 순서가 곧 달력 순서이고, 같은 날 안에서도
     * 먼저 온 이름이 앞에 선다.
     */
    private static List<Holiday> oneRowPerDate(List<Holiday> fetched) {
        return fetched.stream()
                .collect(Collectors.groupingBy(Holiday::date, LinkedHashMap::new, Collectors.toList()))
                .values()
                .stream()
                .map(Holiday::merged)
                .toList();
    }
}
