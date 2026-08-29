package com.jaeychoi.omnime.domain.category;

import java.util.Locale;

/**
 * 카테고리 색상. 클라이언트는 소문자로 주고받는다({@code indigo}). 도메인 상수는 대문자를 유지하고
 * 경계({@link #fromValue(String)}, {@link #value()})에서만 대소문자를 변환한다.
 */
public enum CategoryColor {
    INDIGO,
    ORANGE,
    GREEN,
    SLATE,
    PINK,
    TEAL,
    BROWN,
    RED;

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static CategoryColor fromValue(String value) {
        for (CategoryColor color : values()) {
            if (color.name().equalsIgnoreCase(value)) {
                return color;
            }
        }
        throw new InvalidCategoryColorException(value);
    }
}
