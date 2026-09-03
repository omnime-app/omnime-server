package com.jaeychoi.omnime.domain.holiday;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 커버리지 표의 대역. 실제 표와 같이 (나라, 연도)가 한 행이고 다시 적으면 덮인다. */
final class InMemoryHolidayYearCoverageRepository implements HolidayYearCoverageRepository {

    private final Map<String, HolidayYearCoverage> rows = new HashMap<>();

    /** 무엇을 몇 번 물었는지 세어, 백필이 같은 해를 다시 묻지 않는지 확인할 수 있게 한다. */
    private final List<Integer> recorded = new ArrayList<>();

    @Override
    public Optional<HolidayYearCoverage> find(HolidayCountry country, int year) {
        return Optional.ofNullable(rows.get(key(country, year)));
    }

    @Override
    public void record(HolidayCountry country, int year, HolidayCoverageStatus status, Instant askedAt) {
        rows.put(key(country, year), new HolidayYearCoverage(year, status, askedAt));
        recorded.add(year);
    }

    List<Integer> recordedYears() {
        return List.copyOf(recorded);
    }

    private static String key(HolidayCountry country, int year) {
        return country.name() + ":" + year;
    }
}
