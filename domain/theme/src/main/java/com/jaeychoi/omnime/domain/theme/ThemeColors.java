package com.jaeychoi.omnime.domain.theme;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 테마 하나의 색 한 벌. 모두 {@code #RRGGBB}이다.
 *
 * <p>칸의 이름과 뜻은 앱의 {@code ThemePalette}와 같다. <b>칸을 더하면 앱도 고쳐야 한다</b> — 그래서
 * 목록에 형식 번호({@link ThemeCatalog#FORMAT_VERSION})를 싣는다. 값만 바꾸는 것은 서버만으로 된다.
 */
public record ThemeColors(
        String background,
        String surface,
        /** 눌림·입력칸·오늘 줄처럼 카드보다 한 톤 짙은 채움. */
        String fill,
        String textPrimary,
        String textSecondary,
        String textTertiary,
        String border,
        String accent,
        String accentPressed,
        /** 강조색 위의 글자. */
        String onAccent,
        String holiday,
        String saturday) {

    private static final Pattern HEX = Pattern.compile("#[0-9A-F]{6}");

    public ThemeColors {
        for (String color : new String[] {
            background, surface, fill, textPrimary, textSecondary, textTertiary,
            border, accent, accentPressed, onAccent, holiday, saturday
        }) {
            Objects.requireNonNull(color, "color");
            if (!HEX.matcher(color).matches()) {
                throw new IllegalArgumentException("색은 #RRGGBB(대문자)여야 한다: " + color);
            }
        }
    }
}
