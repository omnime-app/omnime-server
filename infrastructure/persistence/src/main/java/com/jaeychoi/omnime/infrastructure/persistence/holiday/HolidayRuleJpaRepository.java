package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

interface HolidayRuleJpaRepository extends JpaRepository<HolidayRuleEntity, UUID> {

    List<HolidayRuleEntity> findByCountry(HolidayCountry country);
}
