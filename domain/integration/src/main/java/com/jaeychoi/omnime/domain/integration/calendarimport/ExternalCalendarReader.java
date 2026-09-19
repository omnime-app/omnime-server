package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.Collection;
import java.util.List;

import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;

/**
 * 외부 캘린더를 읽는 포트. 쓰지 않는다 — 가져오기는 한 방향이다.
 *
 * <p>자격이 거절되면 {@link CalendarCredentialsRejectedException}을, 그 밖의 실패(연결·시간 초과·5xx·알아볼
 * 수 없는 응답)는 {@link ExternalCalendarUnavailableException}을 던진다. 둘을 가르는 이유는 할 일이 달라서다
 * — 앞의 것은 사용자가 다시 연결해야 풀리고, 뒤의 것은 다음 회차가 다시 시도하면 된다.
 *
 * <p>이벤트 읽기는 두 걸음이다: {@link #versions}로 전부의 주소와 버전을 받고, {@link #events}로 필요한 것만
 * 본문을 받는다. 네이버는 목록 조회({@code calendar-query})에 본문을 싣지 않는다(2026-09-19 실제 계정으로
 * 확인). 한 번에 받는 모양을 기대하면 예약이 하나도 들어오지 않는다.
 */
public interface ExternalCalendarReader {

    /** 그 계정의 캘린더 목록. 자격이 맞는지 확인하는 첫 호출이기도 하다. */
    List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials);

    /**
     * 그 캘린더의 이벤트 <b>전부</b>의 주소와 버전. 기간으로 자르지 않는 이유는 원본에서 사라진 것을 알아내야
     * 해서다 — 기간 밖으로 밀려난 이벤트와 지워진 이벤트가 같은 모양이 되면, 시간이 지난 예약이 Omnime에서
     * 사라진다.
     */
    List<RemoteEventVersion> versions(String providerKey, CalendarCredentials credentials, String calendarUrl);

    /**
     * 그 주소들의 본문. 알아볼 수 없거나 그 사이 사라진 이벤트는 결과에 없다 — 부르는 쪽은 빠진 것을 이번
     * 회차에 건너뛰고 다음 회차에 다시 본다.
     */
    List<RemoteEvent> events(
            String providerKey, CalendarCredentials credentials, String calendarUrl, Collection<String> ids);
}
