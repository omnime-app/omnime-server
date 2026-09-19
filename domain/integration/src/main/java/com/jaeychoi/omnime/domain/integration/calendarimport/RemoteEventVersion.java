package com.jaeychoi.omnime.domain.integration.calendarimport;

/**
 * 본문 없이 받은 이벤트 하나 — 주소와 버전뿐이다. 동기화는 이것으로 대응표와 대조해 새로 생겼거나 바뀐
 * 것만 본문을 받는다.
 */
public record RemoteEventVersion(String id, String version) {}
