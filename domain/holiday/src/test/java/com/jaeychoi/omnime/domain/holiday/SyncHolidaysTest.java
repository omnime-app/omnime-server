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

    /**
     * 출처는 한 날짜를 여러 줄로 준다. 달력이 그리는 것은 하루 한 칸이므로 <b>저장하기 전에</b>
     * 합친다 — 2025년 5월 5일은 어린이날이면서 부처님오신날이었다.
     */
    @Test
    void mergesWhatTheSourceSplitsAcrossRows() {
        List<Holiday> fetched = List.of(
                new Holiday(LocalDate.of(2026, 5, 5), "어린이날", false),
                new Holiday(LocalDate.of(2026, 5, 5), "부처님오신날", false));
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(fetched), holidays);

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026))
                .as("두 줄이 한 행이 된다")
                .isEqualTo(1);
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("어린이날, 부처님오신날");
    }

    /** 출처가 같은 이름을 두 번 줘도 이름이 두 번 적히지 않는다. */
    @Test
    void doesNotRepeatTheSameNameTwice() {
        List<Holiday> fetched = List.of(
                new Holiday(LocalDate.of(2026, 3, 1), "삼일절", false),
                new Holiday(LocalDate.of(2026, 3, 1), "삼일절", false));
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(fetched), holidays);

        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("삼일절");
    }

    /**
     * <b>대체 표시는 전부가 대체일 때만 남는다.</b> 이 값은 "이 날이 쉬는 이유가 대체뿐인가"를 뜻하므로,
     * 원래 공휴일이 하나라도 끼어 있으면 그 날은 대체일이 아니다.
     */
    @Test
    void keepsTheSubstituteMarkOnlyWhenEveryNameIsOne() {
        List<Holiday> mixed = List.of(
                new Holiday(LocalDate.of(2026, 5, 5), "어린이날", false),
                new Holiday(LocalDate.of(2026, 5, 5), "대체공휴일(부처님오신날)", true));
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(mixed), holidays);

        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::substitute)
                .containsExactly(false);
    }

    /** 출처가 날짜순으로 주면 그 순서가 곧 달력 순서다. 합치면서 뒤섞이지 않는다. */
    @Test
    void keepsTheOrderTheSourceGave() {
        List<Holiday> fetched = List.of(
                new Holiday(LocalDate.of(2026, 1, 1), "1월1일", false),
                new Holiday(LocalDate.of(2026, 5, 5), "어린이날", false),
                new Holiday(LocalDate.of(2026, 1, 1), "신정", false));
        SyncHolidays syncHolidays = new SyncHolidays(sourceOf(fetched), holidays);

        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("1월1일, 신정", "어린이날");
    }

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
