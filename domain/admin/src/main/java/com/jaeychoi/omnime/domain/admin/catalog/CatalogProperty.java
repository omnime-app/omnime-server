package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.Set;

/**
 * 이벤트 속성 하나. {@code type}은 {@code string}·{@code int}·{@code bool}이고, {@code koreanName}은 모르면 빈 글이다.
 *
 * <p>나눠 볼 수 있는 것은 {@code string}·{@code bool}뿐이다({@link #breakable()}). {@code int}(길이·초·개수)를 값으로 나누면 값마다 한 칸이
 * 생겨 쓸 수 없다 — 그런 것은 앱이 {@code *_bucket} 같은 구간 글로 보낸다.
 */
public record CatalogProperty(String name, String type, String koreanName) {

    static final Set<String> TYPES = Set.of("string", "int", "bool");

    public boolean breakable() {
        return !"int".equals(type);
    }
}
