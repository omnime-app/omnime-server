package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 한 해를 통째로 주는 조회의 경계. 해가 어디서 갈리는지, 물어볼 수 없는 해가 무엇인지, 그리고
 * <b>답을 어디까지 믿을 수 있다고 말하는지</b>를 고정한다.
 *
 * <p>마지막 것이 이 유스케이스의 핵심이다. 목록만 돌려주던 때는 세 경우가 모두 {@code 200} + 목록이라,
 * 여덟 건짜리 2025년 달력이 완전한 답처럼 그려졌다.
 */
class ListHolidaysTest {

    private static final Instant ASKED_AT = Instant.parse("2026-09-03T00:00:00Z");

    private final InMemoryHolidayRepository holidays = new InMemoryHolidayRepository();
    private final InMemoryHolidayRuleRepository rules = new InMemoryHolidayRuleRepository();
    private final InMemoryHolidayYearCoverageRepository coverage = new InMemoryHolidayYearCoverageRepository();
    private final ListHolidays listHolidays = new ListHolidays(holidays, rules, coverage);

    /** 12월 31일과 1월 1일은 각자의 해에 든다. 이 경계가 틀리면 연말 달력에서 신정이 사라진다. */
    @Test
    void keepsTheYearsApartAtBothEndsOfTheYear() {
        confirm(2026);
        holidays.upsertAll(
                HolidayCountry.KR,
                List.of(
                        new Holiday(LocalDate.of(2025, 12, 25), "기독탄신일", false),
                        new Holiday(LocalDate.of(2026, 1, 1), "1월1일", false),
                        new Holiday(LocalDate.of(2026, 12, 25), "기독탄신일", false),
                        new Holiday(LocalDate.of(2027, 1, 1), "1월1일", false)));

        assertThat(listHolidays.of(2026).holidays())
                .extracting(Holiday::date)
                .containsExactly(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 25));
    }

    /** 같은 날에 공휴일이 둘일 수 있다(2025년 어린이날과 부처님오신날). 둘 다 나와야 한다. */
    @Test
    void handsBackBothHolidaysThatFallOnTheSameDay() {
        confirm(2025);
        holidays.upsertAll(
                HolidayCountry.KR,
                List.of(
                        new Holiday(LocalDate.of(2025, 5, 5), "어린이날", false),
                        new Holiday(LocalDate.of(2025, 5, 5), "부처님오신날", false)));

        assertThat(listHolidays.of(2025).holidays())
                .extracting(Holiday::name)
                .containsExactlyInAnyOrder("어린이날", "부처님오신날");
    }

    /** 출처가 확인해 준 해만 완전하다고 말한다. */
    @Test
    void callsAYearConfirmedOnlyWhenTheSourceAnsweredIt() {
        confirm(2026);
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false)));

        assertThat(listHolidays.of(2026).coverage()).isEqualTo(HolidayCoverage.CONFIRMED);
    }

    /**
     * 출처가 모르는 해는 규칙이 답하되 <b>부분이라고 말한다.</b> 여기서 {@code CONFIRMED}로 답하면
     * 설날과 추석이 빠진 달력이 완전한 것으로 그려진다 — 지금 앱이 겪고 있는 그 상태다.
     */
    @Test
    void fallsBackToTheRulesAndSaysTheAnswerIsOnlyPartial() {
        rules.add(
                HolidayCountry.KR, new HolidayRule("삼일절", 3, 1, 2004, null), new HolidayRule("한글날", 10, 9, 2013, null));

        HolidayCalendar calendar = listHolidays.of(2031);

        assertThat(calendar.coverage()).isEqualTo(HolidayCoverage.PARTIAL);
        assertThat(calendar.holidays())
                .extracting(Holiday::date)
                .containsExactly(LocalDate.of(2031, 3, 1), LocalDate.of(2031, 10, 9));
    }

    /** 규칙의 유효 구간을 조회가 지킨다. 2012년 달력에 한글날이 있으면 안 된다. */
    @Test
    void leavesOutARuleThatDidNotApplyInThatYear() {
        rules.add(
                HolidayCountry.KR, new HolidayRule("삼일절", 3, 1, 2004, null), new HolidayRule("한글날", 10, 9, 2013, null));

        assertThat(listHolidays.of(2012).holidays()).extracting(Holiday::name).containsExactly("삼일절");
    }

    /**
     * 출처도 규칙도 모르는 해. 빈 목록인 것은 예전과 같지만 <b>그 빈 목록이 무엇을 뜻하는지 함께
     * 말한다</b> — 그 해에 공휴일이 없다는 뜻이 아니다.
     */
    @Test
    void admitsWhenItKnowsNothingAboutTheYearAtAll() {
        rules.add(HolidayCountry.KR, new HolidayRule("삼일절", 3, 1, 2004, null));

        HolidayCalendar calendar = listHolidays.of(2003);

        assertThat(calendar.coverage()).isEqualTo(HolidayCoverage.UNKNOWN);
        assertThat(calendar.holidays()).isEmpty();
    }

    /** 물어봤지만 출처가 모른다고 한 해도 규칙으로 답한다. 물어본 기록이 곧 답은 아니다. */
    @Test
    void stillAnswersFromTheRulesForAYearTheSourceSaidItDoesNotKnow() {
        coverage.record(HolidayCountry.KR, 2031, HolidayCoverageStatus.UNAVAILABLE, ASKED_AT);
        rules.add(HolidayCountry.KR, new HolidayRule("삼일절", 3, 1, 2004, null));

        assertThat(listHolidays.of(2031).coverage()).isEqualTo(HolidayCoverage.PARTIAL);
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
        assertThat(listHolidays.of(1900).coverage()).isEqualTo(HolidayCoverage.UNKNOWN);
        assertThat(listHolidays.of(2100).coverage()).isEqualTo(HolidayCoverage.UNKNOWN);
    }

    private void confirm(int year) {
        coverage.record(HolidayCountry.KR, year, HolidayCoverageStatus.CONFIRMED, ASKED_AT);
    }
}
