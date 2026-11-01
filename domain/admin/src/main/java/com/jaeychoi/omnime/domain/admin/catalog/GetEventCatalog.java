package com.jaeychoi.omnime.domain.admin.catalog;

import lombok.RequiredArgsConstructor;

/** 카탈로그를 그대로 준다. 콘솔은 이것으로 이벤트·속성의 이름표를 그린다 — 이벤트가 늘 때 콘솔을 배포하지 않게. */
@RequiredArgsConstructor
public class GetEventCatalog {

    private final EventCatalog catalog;

    public EventCatalogListing get() {
        return new EventCatalogListing(catalog.groups(), catalog.events());
    }
}
