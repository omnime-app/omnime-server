package com.jaeychoi.omnime.domain.integration.calendarimport;

/**
 * 가져오기 연결이 지금 쓸 수 있는지. 외부 캘린더가 자격을 거절하면 {@link #NEEDS_RECONNECT}로 남겨
 * 사용자에게 다시 연결하라고 보여 준다 — 조용히 멈춘 동기화는 새 예약이 안 들어오는 것으로만 보인다.
 */
public enum CalendarAccountStatus {
    CONNECTED,
    NEEDS_RECONNECT
}
