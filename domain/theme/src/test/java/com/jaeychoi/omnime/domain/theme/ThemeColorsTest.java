package com.jaeychoi.omnime.domain.theme;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ThemeColorsTest {

    /** 앱은 #RRGGBB만 읽는다. 소문자·짧은 형식을 받아 두면 같은 색이 두 가지로 적혀 version이 흔들린다. */
    @Test
    void acceptsOnlyUppercaseSixDigitHex() {
        assertThatThrownBy(() -> new ThemeColors(
                        "#fbf7ef", "#FFFDF8", "#EFE7DA", "#3B2F25", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B",
                        "#5E3820", "#FFFFFF", "#BA5139", "#3F6FB0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ThemeColors(
                        "#FFF", "#FFFDF8", "#EFE7DA", "#3B2F25", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B", "#5E3820",
                        "#FFFFFF", "#BA5139", "#3F6FB0"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** standard는 앱이 맨 앞에 두는 기본 테마의 이름이다. 서버가 같은 이름을 내보내면 둘이 부딪힌다. */
    @Test
    void standardIsReservedForTheAppDefault() {
        assertThatThrownBy(() -> ThemeFixtures.theme("standard", 1, ThemeFixtures.readableLight()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
