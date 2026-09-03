package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 바깥 출처를 반영하는 경계. 여기서 지키는 것은 하나다 — <b>출처가 아무것도 주지 않아도 이미 있는
 * 공휴일이 사라지지 않는다.</b>
 */
class SyncHolidaysTest {

    private static final Holiday SEEDED_CHRISTMAS = new Holiday(LocalDate.of(2026, 12, 25), "기독탄신일", false);

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-03T00:00:00Z"), ZoneOffset.UTC);

    private final InMemoryHolidayRepository holidays = new InMemoryHolidayRepository();
    private final InMemoryHolidayYearCoverageRepository coverage = new InMemoryHolidayYearCoverageRepository();

    /**
     * 출처는 한 날짜를 여러 줄로 준다. 달력이 그리는 것은 하루 한 칸이므로 <b>저장하기 전에</b>
     * 합친다 — 2025년 5월 5일은 어린이날이면서 부처님오신날이었다.
     */
    @Test
    void mergesWhatTheSourceSplitsAcrossRows() {
        List<Holiday> fetched = List.of(
                new Holiday(LocalDate.of(2026, 5, 5), "어린이날", false),
                new Holiday(LocalDate.of(2026, 5, 5), "부처님오신날", false));
        SyncHolidays syncHolidays = syncing(fetched);

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026)).isEqualTo(HolidayLookup.Status.ANSWERED);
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
        SyncHolidays syncHolidays = syncing(fetched);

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
        SyncHolidays syncHolidays = syncing(mixed);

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
        SyncHolidays syncHolidays = syncing(fetched);

        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("1월1일, 신정", "어린이날");
    }

    @Test
    void storesWhatTheSourceKnowsAboutThatYear() {
        List<Holiday> fetched = List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false), SEEDED_CHRISTMAS);
        SyncHolidays syncHolidays = syncing(fetched);

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026)).isEqualTo(HolidayLookup.Status.ANSWERED);
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("설날", "기독탄신일");
    }

    /** 자격 증명이 없는 상태. 출처를 부르지 못해도 이미 저장된 공휴일은 그대로다. */
    @Test
    void leavesTheStoredHolidaysAloneWhenTheSourceIsDisabled() {
        holidays.upsertAll(HolidayCountry.KR, List.of(SEEDED_CHRISTMAS));
        SyncHolidays syncHolidays = syncing(HolidayLookup.failed());

        assertThat(syncHolidays.sync(HolidayCountry.KR, 2026)).isEqualTo(HolidayLookup.Status.FAILED);
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).containsExactly(SEEDED_CHRISTMAS);
    }

    /**
     * <b>실패는 적지 않는다.</b> 모름으로 적어 버리면 출처가 돌아오거나 키가 채워진 뒤에도 백필이 그
     * 해를 다시 묻지 않아, 달력이 왜 그대로인지 아무도 모르게 된다.
     */
    @Test
    void recordsNothingWhenTheCallFailedSoThatTheYearGetsAskedAgain() {
        syncing(HolidayLookup.failed()).sync(HolidayCountry.KR, 2026);

        assertThat(coverage.find(HolidayCountry.KR, 2026)).isEmpty();
    }

    /**
     * 출처가 그 해를 모른다고 하면 <b>적어 둔다.</b> 실패와 갈라야 하는 이유가 이것이다 — 적지 않으면
     * 백필이 2003년 이하를 매일 다시 묻는다.
     */
    @Test
    void remembersThatTheSourceDoesNotKnowThatYear() {
        assertThat(syncing(HolidayLookup.unknownYear()).sync(HolidayCountry.KR, 2003))
                .isEqualTo(HolidayLookup.Status.UNKNOWN_YEAR);
        assertThat(coverage.find(HolidayCountry.KR, 2003))
                .get()
                .extracting(HolidayYearCoverage::status)
                .isEqualTo(HolidayCoverageStatus.UNAVAILABLE);
    }

    /** 답을 받은 해는 확인된 해로 적힌다. 이 기록이 있어야 조회가 그 해를 완전하다고 말할 수 있다. */
    @Test
    void marksTheYearConfirmedOnceTheSourceHasAnsweredIt() {
        syncing(List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false))).sync(HolidayCountry.KR, 2026);

        assertThat(coverage.find(HolidayCountry.KR, 2026))
                .get()
                .extracting(HolidayYearCoverage::status)
                .isEqualTo(HolidayCoverageStatus.CONFIRMED);
    }

    /** 같은 해를 두 번 돌려도 행이 늘지 않는다. 주기 작업이 매일 같은 해를 다시 집는다. */
    @Test
    void staysIdempotentWhenTheSameYearIsSyncedAgain() {
        Holiday substitute = new Holiday(LocalDate.of(2026, 10, 5), "대체공휴일", true);
        SyncHolidays syncHolidays = syncing(List.of(substitute));

        syncHolidays.sync(HolidayCountry.KR, 2026);
        syncHolidays.sync(HolidayCountry.KR, 2026);

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).containsExactly(substitute);
    }

    private SyncHolidays syncing(List<Holiday> fetched) {
        return syncing(HolidayLookup.answered(fetched));
    }

    private SyncHolidays syncing(HolidayLookup lookup) {
        return new SyncHolidays((country, year) -> lookup, holidays, coverage, CLOCK);
    }
}
