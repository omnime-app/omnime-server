package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.util.List;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayRule;
import com.jaeychoi.omnime.domain.holiday.HolidayRuleRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaHolidayRuleRepository implements HolidayRuleRepository {

    private final HolidayRuleJpaRepository rules;

    @Override
    public List<HolidayRule> findByCountry(HolidayCountry country) {
        return rules.findByCountry(country).stream()
                .map(HolidayRuleEntity::toDomain)
                .toList();
    }
}
