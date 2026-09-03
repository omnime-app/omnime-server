package com.jaeychoi.omnime.infrastructure.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 2004~2028년 응답을 전부 받아 세어 보니 이름이 39종이었고, 같은 공휴일이 해에 따라 다른 이름으로 왔다.
 * 아래 값은 그때 실제로 본 문자열이다.
 *
 * <p>정규화하지 않으면 <b>이 값이 그대로 달력에 찍힌다</b> — 2015년에 '신정', 2013년에 '어린이 날',
 * 2018년에 '대체휴무일'.
 */
class KasiHolidayNamesTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        // 2018년에 이름이 갈렸다
        "신정, 1월1일",
        "1월1일, 1월1일",
        "석가탄신일, 부처님오신날",
        "부처님오신날, 부처님오신날",
        // 2018년에만 나온 표기
        "대체휴무일, 대체공휴일",
        "대체공휴일, 대체공휴일",
        // 2024년부터 괄호로 사유를 덧붙인다. substitute 불린이 이미 그 사실을 들고 있어 이름은 통일한다
        "대체공휴일(설날), 대체공휴일",
        "대체공휴일(부처님오신날), 대체공휴일",
        "임시공휴일(제21대 대통령 선거), 임시공휴일",
        // 같은 선거가 회차와 표기에 따라 세 이름으로 온다
        "국회의원선거일, 국회의원선거일",
        "국회의원선거, 국회의원선거일",
        "제21대 국회의원선거, 국회의원선거일",
        "동시지방선거일, 전국동시지방선거일",
        "전국동시지방선거, 전국동시지방선거일",
        // 출처의 띄어쓰기 오타. 2013년에만 이렇게 왔다
        "'어린이 날', 어린이날",
        // 바뀐 적 없는 것은 그대로다
        "삼일절, 삼일절",
        "기독탄신일, 기독탄신일",
        "노동절, 노동절",
        "제헌절, 제헌절",
    })
    void bringsEveryYearsSpellingToOneName(String sourceName, String expected) {
        assertThat(KasiHolidayNames.normalize(sourceName)).isEqualTo(expected);
    }

    /**
     * 모르는 이름은 그대로 통과시킨다. 출처가 새 공휴일을 만들었을 때 엉뚱한 이름으로 바꾸는 것보다
     * 낯선 이름이 그대로 보이는 편이 낫고, 그래야 우리가 알아채고 매핑을 고친다.
     */
    @Test
    void leavesANameItDoesNotRecognizeAlone() {
        assertThat(KasiHolidayNames.normalize("우주항공의날")).isEqualTo("우주항공의날");
    }

    /** 괄호만 남는 이름은 없지만, 그렇게 오더라도 빈 이름을 만들지 않는다. */
    @Test
    void neverProducesABlankName() {
        assertThat(KasiHolidayNames.normalize("제21대")).isNotBlank();
    }
}
