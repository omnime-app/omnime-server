package com.jaeychoi.omnime.domain.theme;

final class ThemeFixtures {

    static ThemeColors readableLight() {
        return new ThemeColors(
                "#FBF7EF", "#FFFDF8", "#EFE7DA", "#3B2F25", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B", "#5E3820",
                "#FFFFFF", "#C2553D", "#3F6FB0");
    }

    static ColorTheme theme(String id, int order, ThemeColors colors) {
        return new ColorTheme(id, id.toUpperCase(), ThemeBrightness.LIGHT, ThemeTier.FREE, order, colors);
    }

    private ThemeFixtures() {}
}
