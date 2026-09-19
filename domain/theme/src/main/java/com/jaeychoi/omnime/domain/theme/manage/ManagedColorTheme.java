package com.jaeychoi.omnime.domain.theme.manage;

import java.util.Objects;

import com.jaeychoi.omnime.domain.theme.ColorTheme;

/** 관리 콘솔이 보는 테마. 앱이 받는 것과 달리 내린 것(published=false)도 함께다. */
public record ManagedColorTheme(ColorTheme theme, boolean published) {

    public ManagedColorTheme {
        Objects.requireNonNull(theme, "theme");
    }
}
