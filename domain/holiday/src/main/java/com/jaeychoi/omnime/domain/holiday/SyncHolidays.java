package com.jaeychoi.omnime.domain.holiday;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 바깥 출처가 아는 그 해의 공휴일을 우리 표에 반영하고, <b>물어봤다는 사실을 함께 적는다.</b>
 * 사용자 요청 경로가 아니라 주기 작업이 부른다 — 공휴일은 사용자가 손댈 수 있는 데이터가 아니므로
 * 쓰기 API가 없다.
 *
 * <p>커버리지를 여기서 적는 이유는 <b>표의 행 수로는 유추할 수 없기</b> 때문이다. 출처가 그 해를
 * 모르는 것과 호출이 실패한 것이 표에서 똑같이 0행이고, 그 둘을 가르지 못하면 백필이 매일 같은 해를
 * 다시 묻거나 반대로 영영 묻지 않는다.
 *
 * <p>같은 해를 몇 번 돌려도 결과가 같다. 저장이 (나라, 날짜) 충돌에서 갱신으로 떨어지는 upsert라서다.
 */
@Slf4j
@RequiredArgsConstructor
public class SyncHolidays {

    private final HolidayCalendarSource source;
    private final HolidayRepository holidays;
    private final HolidayYearCoverageRepository coverage;
    private final Clock clock;

    public HolidayLookup.Status sync(HolidayCountry country, int year) {
        HolidayLookup lookup = source.holidaysOf(country, year);
        switch (lookup.status()) {
            case ANSWERED -> {
                List<Holiday> perDate = oneRowPerDate(lookup.holidays());
                int changed = holidays.upsertAll(country, perDate);
                coverage.record(country, year, HolidayCoverageStatus.CONFIRMED, clock.instant());
                log.info(
                        "holiday sync stored {} rows from {} entries for {} {}",
                        changed,
                        lookup.holidays().size(),
                        country,
                        year);
            }
            case UNKNOWN_YEAR -> {
                // 출처가 그 해를 모른다. 적어 두지 않으면 백필이 매일 다시 묻는다.
                coverage.record(country, year, HolidayCoverageStatus.UNAVAILABLE, clock.instant());
                log.debug("holiday source does not know {} {}", country, year);
            }
            case FAILED -> {
                // **아무것도 적지 않는다.** 실패를 모름으로 적으면 출처가 돌아온 뒤에도 그 해를
                // 다시 묻지 않는다. 지우지 않는 upsert라 이미 있는 행은 그대로 남는다.
                log.warn("holiday sync for {} {} failed; will retry", country, year);
            }
        }
        return lookup.status();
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
