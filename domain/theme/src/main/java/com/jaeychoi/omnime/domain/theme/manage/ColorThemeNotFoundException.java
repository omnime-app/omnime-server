package com.jaeychoi.omnime.domain.theme.manage;

public class ColorThemeNotFoundException extends RuntimeException {

    public ColorThemeNotFoundException(String themeId) {
        super("없는 테마다: " + themeId);
    }
}
