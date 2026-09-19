package com.jaeychoi.omnime.domain.theme;

import java.util.Objects;

/**
 * 앱에서 고를 수 있는 컬러 테마 하나.
 *
 * <p>앱의 "기본" 테마는 여기 없다 — 시스템 색으로 폰의 밝게/어둡게를 따르는 것이라 서버가 색을 정할 수
 * 없다. 앱이 늘 맨 앞에 둔다.
 *
 * @param id 앱이 저장하는 이름. 한 번 내보내면 바꾸지 않는다 — 고른 사람의 설정이 이 이름을 가리킨다.
 */
public record ColorTheme(
        String id, String name, ThemeBrightness brightness, ThemeTier tier, int sortOrder, ThemeColors colors) {

    public ColorTheme {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(brightness, "brightness");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(colors, "colors");
        if ("standard".equals(id)) {
            throw new IllegalArgumentException("standard는 앱의 기본 테마 이름이라 쓸 수 없다");
        }
    }
}
