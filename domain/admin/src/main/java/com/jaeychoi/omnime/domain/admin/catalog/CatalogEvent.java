package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.List;
import java.util.Optional;

/**
 * 카탈로그의 이벤트 한 줄. {@code koreanName}·{@code meaning}·{@code group}·{@code since}(처음 보낸 앱 버전)는 모르면 빈 글이다 — 짐작으로
 * 채우지 않는다. 빈 묶음은 콘솔이 "묶음 없음"으로 그린다.
 */
public record CatalogEvent(
        String name, String koreanName, String meaning, String group, String since, List<CatalogProperty> properties) {

    public CatalogEvent {
        properties = List.copyOf(properties);
    }

    public Optional<CatalogProperty> property(String name) {
        return properties.stream()
                .filter(property -> property.name().equals(name))
                .findFirst();
    }
}
