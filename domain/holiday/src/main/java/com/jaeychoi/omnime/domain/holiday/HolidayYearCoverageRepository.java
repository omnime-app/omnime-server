package com.jaeychoi.omnime.domain.holiday;

import java.time.Instant;
import java.util.Optional;

public interface HolidayYearCoverageRepository {

    Optional<HolidayYearCoverage> find(HolidayCountry country, int year);

    /** 같은 해를 다시 적으면 덮어쓴다. 물어본 결과가 뒤집히는 것이 정상이기 때문이다. */
    void record(HolidayCountry country, int year, HolidayCoverageStatus status, Instant askedAt);
}
