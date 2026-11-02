package com.jaeychoi.omnime.domain.schedule.lunar;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.Test;

/** 음력 달 자료 파일과 찾아보기. 값은 자료 파일에서 읽은 것이고, 이 시험은 음력을 셈하지 않는다. */
class LunarCalendarTest {

    /**
     * 자료 파일의 SHA-256. <b>omnime-ios가 같은 값을 단언한다</b> — 서버와 앱의 두 엔진이 같은 자료를 본다는 것을 이 상수 하나가 증명한다.
     * 파일을 다시 받으면(판 번호를 올리면) 두 저장소의 상수를 함께 바꾼다.
     */
    static final String KOREAN_SHA256 = "7dcd0f39a56d6f4c769c00dfe1696b639a85d7be90ad80a326bf8e88caa2b9b4";

    static final String KOREAN_VERSION = "2026-11-02.1";

    private final LunarCalendar korean = LunarCalendarKind.KOREAN.table();

    @Test
    void dataFileIsTheSameFileTheAppBundles() throws IOException, NoSuchAlgorithmException {
        byte[] bytes;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("lunar/korean.json")) {
            assertThat(in).isNotNull();
            bytes = in.readAllBytes();
        }

        String sha =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));

        assertThat(sha).isEqualTo(KOREAN_SHA256);
    }

    @Test
    void readsVersionAndRangeFromTheFile() {
        assertThat(korean.kind()).isEqualTo(LunarCalendarKind.KOREAN);
        assertThat(korean.version()).isEqualTo(KOREAN_VERSION);
        assertThat(korean.firstYear()).isEqualTo(1900);
        assertThat(korean.lastYear()).isEqualTo(2049);
        assertThat(korean.months().getFirst()).isEqualTo(new LunarMonth(1900, 1, false, LocalDate.of(1900, 1, 31), 29));
        assertThat(korean.months().getLast())
                .isEqualTo(new LunarMonth(2049, 12, false, LocalDate.of(2049, 12, 25), 29));
    }

    @Test
    void everyYearHasTwelveOrThirteenMonthsAndEveryLeapFollowsItsMonth() {
        for (int year = korean.firstYear(); year <= korean.lastYear(); year++) {
            int y = year;
            List<LunarMonth> months =
                    korean.months().stream().filter(month -> month.year() == y).toList();
            assertThat(months.size()).as("음력 %d년", year).isBetween(12, 13);
            for (LunarMonth month : months) {
                if (month.leap()) {
                    assertThat(korean.month(year, month.month(), false))
                            .as("음력 %d년 윤%d월", year, month.month())
                            .hasValueSatisfying(
                                    normal -> assertThat(normal.solarEnd()).isEqualTo(month.solarStart()));
                }
            }
        }
    }

    @Test
    void mapsSolarDateToLunarDateBothWays() {
        // 사례표의 날(2026-02-17 = 음력 1월 1일, 2025-08-03 = 음력 윤6월 10일)과 자료의 처음·끝.
        assertThat(korean.lunarOf(LocalDate.of(2026, 2, 17))).contains(new LunarDate(2026, 1, 1, false));
        assertThat(korean.lunarOf(LocalDate.of(2025, 8, 3))).contains(new LunarDate(2025, 6, 10, true));
        assertThat(korean.lunarOf(LocalDate.of(1900, 1, 31))).contains(new LunarDate(1900, 1, 1, false));
        assertThat(korean.lunarOf(LocalDate.of(2050, 1, 22))).contains(new LunarDate(2049, 12, 29, false));

        LunarMonth leapSix = korean.month(2025, 6, true).orElseThrow();
        assertThat(leapSix.dayOf(10)).isEqualTo(LocalDate.of(2025, 8, 3));
        assertThat(korean.month(2026, 6, true)).isEmpty();
    }

    @Test
    void hasNoLunarDateOutsideTheData() {
        assertThat(korean.lunarOf(LocalDate.of(1900, 1, 30))).isEmpty();
        assertThat(korean.lunarOf(LocalDate.of(2050, 1, 23))).isEmpty();
        assertThat(korean.month(2050, 1, false)).isEmpty();
    }

    @Test
    void missingThirtiethFallsOnTheMonthsLastDay() {
        LunarMonth shortMonth = korean.months().stream()
                .filter(month -> month.days() == 29)
                .findFirst()
                .orElseThrow();

        assertThat(shortMonth.dayOf(30)).isEqualTo(shortMonth.dayOf(29));
        assertThat(shortMonth.dayOf(29)).isEqualTo(shortMonth.solarStart().plusDays(28));
    }

    @Test
    void namesOnlyKnownCalendars() {
        assertThat(LunarCalendarKind.named("KOREAN")).contains(LunarCalendarKind.KOREAN);
        assertThat(LunarCalendarKind.named("CHINESE")).isEmpty();
        assertThat(LunarCalendarKind.named(null)).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> LunarCalendarKind.require("korean"))
                .isInstanceOf(LunarCalendarUnsupportedException.class);
    }
}
