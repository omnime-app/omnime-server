package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

interface HolidayYearCoverageJpaRepository extends JpaRepository<HolidayYearCoverageEntity, HolidayYearCoverageId> {

    Optional<HolidayYearCoverageEntity> findByCountryAndYear(HolidayCountry country, int year);

    /**
     * 넣거나 덮는다. 읽고 나서 넣지 않는 이유는 갱신 작업과 백필이 겹쳐 돌 수 있고, 그때 둘 다
     * "없음"을 보기 때문이다. 충돌 판정은 기본 키에 맡긴다.
     *
     * <p>{@code status}를 문자열로 넘긴다. 컬럼이 {@code VARCHAR}라 열거형을 그대로 주면 파생 질의와
     * 달리 네이티브 질의에서는 형이 맞지 않는다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO holiday_year_coverage (country, year, status, asked_at)
                    VALUES (:country, :year, :status, :askedAt)
                    ON CONFLICT (country, year) DO UPDATE SET
                        status = EXCLUDED.status,
                        asked_at = EXCLUDED.asked_at
                    """,
            nativeQuery = true)
    void upsert(
            @Param("country") String country,
            @Param("year") int year,
            @Param("status") String status,
            @Param("askedAt") Instant askedAt);
}
