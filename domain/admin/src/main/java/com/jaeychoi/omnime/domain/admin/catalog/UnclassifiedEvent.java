package com.jaeychoi.omnime.domain.admin.catalog;

/** 카탈로그에 없는데 들어온 이벤트 이름 하나와 그 건수. 속성은 보지 않는다. */
public record UnclassifiedEvent(String name, long count) {}
