package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.time.Instant;
import java.util.Optional;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayCoverageStatus;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverage;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaHolidayYearCoverageRepository implements HolidayYearCoverageRepository {

    private final HolidayYearCoverageJpaRepository coverage;
    private final TransactionTemplate transactions;

    @Override
    public Optional<HolidayYearCoverage> find(HolidayCountry country, int year) {
        return coverage.findByCountryAndYear(country, year).map(HolidayYearCoverageEntity::toDomain);
    }

    @Override
    public void record(HolidayCountry country, int year, HolidayCoverageStatus status, Instant askedAt) {
        transactions.executeWithoutResult(ignored -> coverage.upsert(country.name(), year, status.name(), askedAt));
    }
}
