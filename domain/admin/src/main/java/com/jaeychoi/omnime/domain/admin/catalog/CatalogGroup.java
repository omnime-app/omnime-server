package com.jaeychoi.omnime.domain.admin.catalog;

/** 이벤트 묶음 하나. {@code key}는 기능 목록과 같은 열쇠({@code ai}·{@code team} …), {@code name}은 콘솔에 보이는 말이다. */
public record CatalogGroup(String key, String name) {}
