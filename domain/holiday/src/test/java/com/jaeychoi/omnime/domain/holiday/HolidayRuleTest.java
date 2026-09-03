package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/**
 * 규칙의 유효 구간. <b>"연도가 달라져도 안 바뀌는 공휴일"이 실은 바뀐다</b> — 이 테스트가 지키는 것이
 * 그 사실이고, 구간이 없으면 과거 달력이 자신 있게 거짓말을 한다.
 *
 * <p>아래 연도는 KASI 2004~2028년 응답에서 실제로 읽은 것이다.
 */
class HolidayRuleTest {

    /** 한글날은 1991~2012년에 공휴일이 아니었다. KASI도 2013년부터 준다. */
    @Test
    void keepsHangeulDayOutOfTheYearsItWasNotAHolidayIn() {
        HolidayRule hangeulDay = new HolidayRule("한글날", 10, 9, 2013, null);

        assertThat(hangeulDay.appliesTo(2012)).isFalse();
        assertThat(hangeulDay.appliesTo(2013)).isTrue();
        assertThat(hangeulDay.appliesTo(2028)).isTrue();
    }

    /**
     * 제헌절은 2007년까지 공휴일이었다가 2026년에 돌아왔다. 한 공휴일이 여러 구간을 갖는다 —
     * 이름만으로 잡을 수 없는 것이 이 경우다.
     */
    @Test
    void handlesAHolidayThatWasRemovedAndThenBroughtBack() {
        HolidayRule before = new HolidayRule("제헌절", 7, 17, 2004, 2007);
        HolidayRule after = new HolidayRule("제헌절", 7, 17, 2026, null);

        assertThat(before.appliesTo(2007)).isTrue();
        assertThat(before.appliesTo(2008)).isFalse();
        assertThat(after.appliesTo(2025)).isFalse();
        assertThat(after.appliesTo(2026)).isTrue();
    }

    /** 식목일은 2005년이 마지막이다. 그 뒤 달력에 4월 5일을 빨갛게 칠하면 안 된다. */
    @Test
    void stopsArborDayAfterItsLastYear() {
        HolidayRule arborDay = new HolidayRule("식목일", 4, 5, 2004, 2005);

        assertThat(arborDay.appliesTo(2005)).isTrue();
        assertThat(arborDay.appliesTo(2006)).isFalse();
    }

    @Test
    void buildsTheDateForTheYearItIsAskedAbout() {
        Holiday made = new HolidayRule("삼일절", 3, 1, 2004, null).on(2031);

        assertThat(made.date()).isEqualTo(LocalDate.of(2031, 3, 1));
        assertThat(made.name()).isEqualTo("삼일절");
        assertThat(made.substitute()).as("규칙이 만드는 것은 원래 공휴일이다. 대체공휴일은 출처만 안다").isFalse();
    }

    /** 끝이 시작보다 앞설 수는 없다. 뒤집힌 구간은 아무 해에도 걸리지 않아 조용히 사라진다. */
    @Test
    void refusesAWindowThatEndsBeforeItBegins() {
        assertThatThrownBy(() -> new HolidayRule("삼일절", 3, 1, 2020, 2019)).isInstanceOf(IllegalArgumentException.class);
    }
}
