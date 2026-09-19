package com.jaeychoi.omnime.domain.theme;

import lombok.RequiredArgsConstructor;

/**
 * 앱에 내려 줄 테마 목록. <b>글자가 읽히지 않는 테마는 빼고 내보낸다</b>({@link ThemeContrast}) — 저장할 때
 * 막는 것이 먼저지만, 기준을 올리거나 손으로 넣은 행이 있으면 그 한 벌 때문에 앱 화면이 읽히지 않게 된다.
 */
@RequiredArgsConstructor
public class ListColorThemes {

    private final ColorThemeRepository themes;

    public ThemeCatalog list() {
        return ThemeCatalog.of(themes.findPublished().stream()
                .filter(theme -> ThemeContrast.problems(theme.colors()).isEmpty())
                .toList());
    }
}
