package com.jaeychoi.omnime.domain.holiday;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 실제 표와 같은 규칙으로 동작하는 대역: (나라, 날짜, 이름)이 한 행이고, 저장은 지우지 않는 upsert이며,
 * 조회는 날짜·이름 순으로 나온다. 정렬을 여기서 흉내 내지 않으면 유스케이스 테스트가 SQL의 순서에
 * 기대게 된다.
 */
final class InMemoryHolidayRepository implements HolidayRepository {

    private final Map<HolidayCountry, List<Holiday>> rows = new EnumMap<>(HolidayCountry.class);

    @Override
    public List<Holiday> findByCountryAndYear(HolidayCountry country, int year) {
        return rows.getOrDefault(country, List.of()).stream()
                .filter(holiday -> holiday.date().getYear() == year)
                .sorted(Comparator.comparing(Holiday::date).thenComparing(Holiday::name))
                .toList();
    }

    @Override
    public int upsertAll(HolidayCountry country, Collection<Holiday> holidays) {
        List<Holiday> stored = rows.computeIfAbsent(country, key -> new ArrayList<>());
        for (Holiday holiday : holidays) {
            stored.removeIf(existing ->
                    existing.date().equals(holiday.date()) && existing.name().equals(holiday.name()));
            stored.add(holiday);
        }
        return holidays.size();
    }
}
