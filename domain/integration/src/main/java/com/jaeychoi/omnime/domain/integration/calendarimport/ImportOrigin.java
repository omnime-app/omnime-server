package com.jaeychoi.omnime.domain.integration.calendarimport;

/**
 * 가져온 일정이 어느 캘린더에서 왔는지. 일정의 출처 칸에 그대로 적혀 앱이 "네이버 예약에서 가져옴"을
 * 그린다. {@code calendarName}은 화면용이고 맞대 보는 일은 {@code calendarUrl}로 한다.
 */
public record ImportOrigin(String providerKey, String calendarUrl, String calendarName) {}
