package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.List;

/**
 * 외부 캘린더를 읽는 포트. 쓰지 않는다 — 가져오기는 한 방향이다.
 *
 * <p>자격이 거절되면 {@link CalendarCredentialsRejectedException}을, 그 밖의 실패(연결·시간 초과·5xx·알아볼
 * 수 없는 응답)는 {@link ExternalCalendarUnavailableException}을 던진다. 둘을 가르는 이유는 할 일이 달라서다
 * — 앞의 것은 사용자가 다시 연결해야 풀리고, 뒤의 것은 다음 회차가 다시 시도하면 된다.
 */
public interface ExternalCalendarReader {

    /** 그 계정의 캘린더 목록. 자격이 맞는지 확인하는 첫 호출이기도 하다. */
    List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials);

    /**
     * 그 캘린더의 이벤트 <b>전부</b>. 기간으로 자르지 않는 이유는 원본에서 사라진 것을 알아내야 해서다 —
     * 기간 밖으로 밀려난 이벤트와 지워진 이벤트가 같은 모양이 되면, 시간이 지난 예약이 Omnime에서
     * 사라진다.
     */
    List<RemoteEvent> events(String providerKey, CalendarCredentials credentials, String calendarUrl);
}
