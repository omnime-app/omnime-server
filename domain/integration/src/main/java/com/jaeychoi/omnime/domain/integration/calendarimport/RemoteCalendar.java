package com.jaeychoi.omnime.domain.integration.calendarimport;

/** 외부 계정 안의 캘린더 하나. {@code url}은 제공자 안에서 그 캘린더를 가리키는 변하지 않는 주소다. */
public record RemoteCalendar(String url, String name) {}
