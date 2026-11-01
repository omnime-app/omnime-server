package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.List;

/** 콘솔의 이름표 — 묶음과 이벤트 전부, 카탈로그 차례로. */
public record EventCatalogListing(List<CatalogGroup> groups, List<CatalogEvent> events) {

    public EventCatalogListing {
        groups = List.copyOf(groups);
        events = List.copyOf(events);
    }
}
