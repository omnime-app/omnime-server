package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

interface HolidayJpaRepository extends JpaRepository<HolidayEntity, UUID> {

    /**
     * 해를 SQL의 {@code EXTRACT}가 아니라 날짜 구간으로 자른다. 컬럼에 함수를 씌우면
     * {@code idx_holidays_country_date}를 쓰지 못하고 표를 통째로 훑는다.
     */
    List<HolidayEntity> findByCountryAndDateBetweenOrderByDateAscNameAsc(
            HolidayCountry country, LocalDate from, LocalDate to);

    /**
     * 넣거나 갱신한다. 읽고 나서 넣지 않는 이유는 주기 작업이 배포와 겹쳐 두 번 돌 수 있고, 그때 읽기와
     * 쓰기 사이에서 둘 다 "없음"을 보기 때문이다. 충돌 판정은 유니크 제약에 맡긴다.
     *
     * <p>{@code id}는 새 행일 때만 쓰인다. 갱신되는 것은 {@code substitute} 하나다 — 나머지 셋은
     * 충돌 키 자체라 바뀔 수 없고, 바뀐다면 그것은 같은 공휴일이 아니다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO holidays (id, country, date, name, substitute)
                    VALUES (CAST(:id AS uuid), :country, CAST(:date AS date), :name, :substitute)
                    ON CONFLICT (country, date) DO UPDATE SET
                        name = EXCLUDED.name,
                        substitute = EXCLUDED.substitute,
                        updated_at = NOW()
                    """,
            nativeQuery = true)
    void upsert(
            @Param("id") UUID id,
            @Param("country") String country,
            @Param("date") LocalDate date,
            @Param("name") String name,
            @Param("substitute") boolean substitute);
}
