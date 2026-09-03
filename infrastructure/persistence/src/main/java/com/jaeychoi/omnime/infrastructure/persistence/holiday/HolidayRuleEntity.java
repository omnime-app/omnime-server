package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayRule;

@Entity
@Table(name = "holiday_rules")
class HolidayRuleEntity {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HolidayCountry country;

    @Column(nullable = false)
    private String name;

    @Column(name = "month", nullable = false)
    private int month;

    @Column(name = "day", nullable = false)
    private int day;

    @Column(name = "from_year", nullable = false)
    private int fromYear;

    /** 아직 유효하면 비어 있다. */
    @Column(name = "to_year")
    private Integer toYear;

    protected HolidayRuleEntity() {}

    HolidayRule toDomain() {
        return new HolidayRule(name, month, day, fromYear, toYear);
    }
}
