package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import java.time.LocalDate;
import java.time.Month;
import java.util.Collection;
import java.util.List;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없다. 한 해의 upsert가 한
 * 트랜잭션이어야 하는 이유는, 나뉘면 절반만 반영된 해가 남고 그 상태의 달력은 어느 쪽으로도 맞지
 * 않기 때문이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaHolidayRepository implements HolidayRepository {

    private final HolidayJpaRepository holidays;
    private final TransactionTemplate transactions;

    @Override
    public List<Holiday> findByCountryAndYear(HolidayCountry country, int year) {
        return holidays
                .findByCountryAndDateBetweenOrderByDateAscNameAsc(
                        country, LocalDate.of(year, Month.JANUARY, 1), LocalDate.of(year, Month.DECEMBER, 31))
                .stream()
                .map(HolidayEntity::toDomain)
                .toList();
    }

    /**
     * 한 문장씩 보낸다. 여러 행을 한 INSERT에 담으면 같은 응답에 같은 (날짜, 이름)이 두 번 들어왔을 때
     * PostgreSQL이 "한 행을 두 번 갱신할 수 없다"로 문장 전체를 거절한다. 출처가 중복을 준 것이 한
     * 해를 통째로 버릴 이유는 아니고, 한 해는 몇십 건이라 왕복이 늘어도 싸다.
     */
    @Override
    public int upsertAll(HolidayCountry country, Collection<Holiday> incoming) {
        if (incoming.isEmpty()) {
            return 0;
        }
        transactions.executeWithoutResult(status -> incoming.forEach(holiday -> holidays.upsert(
                UuidV7.generate(), country.name(), holiday.date(), holiday.name(), holiday.substitute())));
        return incoming.size();
    }
}
