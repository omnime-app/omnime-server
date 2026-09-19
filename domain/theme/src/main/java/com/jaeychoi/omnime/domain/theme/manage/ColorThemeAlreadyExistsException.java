package com.jaeychoi.omnime.domain.theme.manage;

public class ColorThemeAlreadyExistsException extends RuntimeException {

    public ColorThemeAlreadyExistsException(String themeId) {
        super("이미 있는 테마 이름이다: " + themeId);
    }
}
