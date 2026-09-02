package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** 한 해를 통째로 주는 조회의 경계. 해가 어디서 갈리는지와, 물어볼 수 없는 해가 무엇인지를 고정한다. */
class ListHolidaysTest {

    private final InMemoryHolidayRepository holidays = new InMemoryHolidayRepository();
    private final ListHolidays listHolidays = new ListHolidays(holidays);

    /** 12월 31일과 1월 1일은 각자의 해에 든다. 이 경계가 틀리면 연말 달력에서 신정이 사라진다. */
    @Test
    void keepsTheYearsApartAtBothEndsOfTheYear() {
        holidays.upsertAll(
                HolidayCountry.KR,
                List.of(
                        new Holiday(LocalDate.of(2025, 12, 25), "기독탄신일", false),
                        new Holiday(LocalDate.of(2026, 1, 1), "1월1일", false),
                        new Holiday(LocalDate.of(2026, 12, 25), "기독탄신일", false),
                        new Holiday(LocalDate.of(2027, 1, 1), "1월1일", false)));

        assertThat(listHolidays.of(2026))
                .extracting(Holiday::date)
                .containsExactly(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 25));
    }

    /** 같은 날에 공휴일이 둘일 수 있다(2025년 어린이날과 부처님오신날). 둘 다 나와야 한다. */
    @Test
    void handsBackBothHolidaysThatFallOnTheSameDay() {
        holidays.upsertAll(
                HolidayCountry.KR,
                List.of(
                        new Holiday(LocalDate.of(2025, 5, 5), "어린이날", false),
                        new Holiday(LocalDate.of(2025, 5, 5), "부처님오신날", false)));

        assertThat(listHolidays.of(2025)).extracting(Holiday::name).containsExactlyInAnyOrder("어린이날", "부처님오신날");
    }

    /** 아직 채우지 못한 해는 빈 목록이다. 공개 메서드는 {@code null}을 돌려주지 않는다. */
    @Test
    void answersAnEmptyListForAYearThatHasNoRowsYet() {
        assertThat(listHolidays.of(2099)).isEmpty();
    }

    /**
     * 범위 밖의 해는 빈 200이 아니라 거절이다. 빈 목록으로 답하면 오타 난 연도와 "그 해에는 공휴일이
     * 없다"가 클라이언트에서 구별되지 않는다.
     */
    @Test
    void refusesAYearOutsideTheCalendarRange() {
        assertThatThrownBy(() -> listHolidays.of(0)).isInstanceOf(InvalidHolidayYearException.class);
        assertThatThrownBy(() -> listHolidays.of(1899)).isInstanceOf(InvalidHolidayYearException.class);
        assertThatThrownBy(() -> listHolidays.of(2101)).isInstanceOf(InvalidHolidayYearException.class);
    }

    @Test
    void acceptsBothEndsOfTheCalendarRange() {
        assertThat(listHolidays.of(1900)).isEmpty();
        assertThat(listHolidays.of(2100)).isEmpty();
    }
}
