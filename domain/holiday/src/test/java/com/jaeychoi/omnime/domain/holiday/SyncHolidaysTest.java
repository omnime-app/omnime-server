package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 바깥 출처를 반영하는 경계. 여기서 지키는 것은 하나다 — <b>출처가 아무것도 주지 않아도 이미 있는
 * 공휴일이 사라지지 않는다.</b>
 */
class SyncHolidaysTest {

    private static final Holiday SEEDED_CHRISTMAS = new Holiday(LocalDate.of(2026, 12, 25), "기독탄신일", false);

    private final InMemoryHolidayRepository holidays = new InMemoryHolidayRepository();

    @Test
    void storesWhatTheSourceKnowsAboutThatYear() {
        List<Holiday> fetched = List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false), SEEDED_CHRISTMAS);
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(fetched), holidays);

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026)).isEqualTo(2);
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("설날", "기독탄신일");
    }

    /** 자격 증명이 없는 지금의 기본 상태. 출처가 비어 있어도 시드로 넣은 양력 공휴일은 그대로다. */
    @Test
    void leavesTheStoredHolidaysAloneWhenTheSourceIsDisabled() {
        holidays.upsertAll(HolidayCountry.KR, List.of(SEEDED_CHRISTMAS));
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(List.of()), holidays);

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026)).isZero();
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).containsExactly(SEEDED_CHRISTMAS);
    }

    /** 같은 해를 두 번 돌려도 행이 늘지 않는다. 주기 작업이 매일 같은 해를 다시 집는다. */
    @Test
    void staysIdempotentWhenTheSameYearIsSyncedAgain() {
        Holiday substitute = new Holiday(LocalDate.of(2026, 10, 5), "대체공휴일", true);
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(List.of(substitute)), holidays);

        syncHolidays.sync(HolidayCountry.KR, 2026);
        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).containsExactly(substitute);
    }

    private static HolidayCalendarSource sourceOf(List<Holiday> holidays) {
        return (country, year) -> holidays;
    }
}
