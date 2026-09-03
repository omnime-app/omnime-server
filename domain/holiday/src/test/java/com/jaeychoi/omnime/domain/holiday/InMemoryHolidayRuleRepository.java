package com.jaeychoi.omnime.domain.holiday;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 규칙표의 대역. 유스케이스가 거르는 조건은 {@link HolidayRule#appliesTo(int)} 하나이므로 여기서 거르지 않는다. */
final class InMemoryHolidayRuleRepository implements HolidayRuleRepository {

    private final Map<HolidayCountry, List<HolidayRule>> rows = new EnumMap<>(HolidayCountry.class);

    @Override
    public List<HolidayRule> findByCountry(HolidayCountry country) {
        return List.copyOf(rows.getOrDefault(country, List.of()));
    }

    void add(HolidayCountry country, HolidayRule... rules) {
        rows.computeIfAbsent(country, key -> new ArrayList<>()).addAll(List.of(rules));
    }
}
