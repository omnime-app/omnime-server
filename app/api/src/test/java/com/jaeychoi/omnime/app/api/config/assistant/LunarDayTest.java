package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** 음력 날은 적힌 달·날 그대로, 메모에 "음력 M월 D일" — 생일·기념일이면 해마다 도는 기념일이다(실측 10-31: 양력으로 바꿔 보통 일정으로 냈다). */
class LunarDayTest {

    @Test
    void theMonthAndDayAreKeptAsWritten() {
        LunarDay day = LunarDay.in("음력 3월 3일 엄마 생신").orElseThrow();

        assertThat(day.note()).isEqualTo("음력 3월 3일");
        assertThat(day.nextFrom(LocalDate.of(2026, 10, 31))).isEqualTo(LocalDate.of(2027, 3, 3));
        assertThat(day.nextFrom(LocalDate.of(2026, 3, 3))).isEqualTo(LocalDate.of(2026, 3, 3));
    }

    @Test
    void onlyALunarDayCounts() {
        assertThat(LunarDay.in("3월 3일 엄마 생신")).isEmpty();
        assertThat(LunarDay.in("음력 13월 3일")).isEmpty();
        assertThat(LunarDay.in("음력8월15일 추석")).isPresent();
    }

    @Test
    void aBirthdayIsYearlyButAMealOnItIsNot() {
        assertThat(LunarDay.yearly("음력 3월 3일 엄마 생신")).isTrue();
        assertThat(LunarDay.yearly("음력 9월 9일 할아버지 제사")).isTrue();
        assertThat(LunarDay.yearly("음력 3월 3일 엄마 생신 식사")).isFalse();
        assertThat(LunarDay.yearly("음력 1월 1일 설날 여행")).isFalse();
    }
}
