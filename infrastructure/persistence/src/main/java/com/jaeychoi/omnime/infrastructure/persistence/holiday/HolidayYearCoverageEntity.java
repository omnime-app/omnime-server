package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayCoverageStatus;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverage;

@Entity
@Table(name = "holiday_year_coverage")
@IdClass(HolidayYearCoverageId.class)
class HolidayYearCoverageEntity {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HolidayCountry country;

    @Id
    @Column(name = "year", nullable = false)
    private int year;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HolidayCoverageStatus status;

    @Column(name = "asked_at", nullable = false)
    private Instant askedAt;

    protected HolidayYearCoverageEntity() {}

    HolidayYearCoverage toDomain() {
        return new HolidayYearCoverage(year, status, askedAt);
    }
}
