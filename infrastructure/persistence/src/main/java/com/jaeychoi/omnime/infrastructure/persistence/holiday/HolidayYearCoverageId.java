package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.io.Serializable;
import java.util.Objects;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

/** {@code (country, year)} 복합 키. 연도 하나에 기록 하나이므로 대리 키를 두지 않는다. */
class HolidayYearCoverageId implements Serializable {

    private HolidayCountry country;
    private int year;

    protected HolidayYearCoverageId() {}

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof HolidayYearCoverageId that)) {
            return false;
        }
        return year == that.year && country == that.country;
    }

    @Override
    public int hashCode() {
        return Objects.hash(country, year);
    }
}
