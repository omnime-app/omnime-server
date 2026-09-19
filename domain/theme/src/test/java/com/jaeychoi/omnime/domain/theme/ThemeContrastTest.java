package com.jaeychoi.omnime.domain.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class ThemeContrastTest {

    @Test
    void blackOnWhiteIsTwentyOneToOne() {
        assertThat(ThemeContrast.ratio("#000000", "#FFFFFF")).isCloseTo(21, within(0.01));
        assertThat(ThemeContrast.ratio("#777777", "#777777")).isCloseTo(1, within(0.01));
    }

    @Test
    void aReadableThemeHasNoProblems() {
        assertThat(ThemeContrast.problems(ThemeFixtures.readableLight())).isEmpty();
    }

    /** 옅은 바탕에 옅은 글자. 눈으로 고르다 보면 가장 쉽게 나오는 실수다. */
    @Test
    void faintTextOnAPaleBackgroundIsReported() {
        ThemeColors faint = new ThemeColors(
                "#FBF7EF", "#FFFDF8", "#EFE7DA", "#C9BFB2", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B", "#5E3820",
                "#FFFFFF", "#C2553D", "#3F6FB0");

        assertThat(ThemeContrast.problems(faint)).anyMatch(problem -> problem.startsWith("본문 글자 / 바탕"));
    }
}
