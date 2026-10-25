package com.jaeychoi.omnime.app.api.e2e;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEventVersion;

/**
 * 네이버 CalDAV 대신 시험이 정한 예약을 돌려준다. 아이디마다 예약 캘린더 하나와 그 안의 이벤트를 둔다 — 여러 사람이 같은
 * 이벤트 주소를 써도 사람마다 따로 가져오는지 보려고 아이디로 가른다. 바깥으로는 한 번도 나가지 않는다.
 */
final class FakeCalendarReader implements ExternalCalendarReader {

    static final String BOOKING_CALENDAR = "/calendar/booking/";

    private final Map<String, Map<String, RemoteEvent>> eventsByUsername = new ConcurrentHashMap<>();

    void put(String username, RemoteEvent event) {
        eventsByUsername.computeIfAbsent(username, key -> new LinkedHashMap<>()).put(event.id(), event);
    }

    void remove(String username, String eventId) {
        eventsByUsername.getOrDefault(username, Map.of()).remove(eventId);
    }

    @Override
    public List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials) {
        return List.of(new RemoteCalendar(BOOKING_CALENDAR, "네이버 예약"), new RemoteCalendar("/calendar/mine/", "내 캘린더"));
    }

    @Override
    public List<RemoteEventVersion> versions(String providerKey, CalendarCredentials credentials, String calendarUrl) {
        if (!BOOKING_CALENDAR.equals(calendarUrl)) {
            return List.of();
        }
        return eventsByUsername.getOrDefault(credentials.username(), Map.of()).values().stream()
                .map(event -> new RemoteEventVersion(event.id(), event.version()))
                .toList();
    }

    @Override
    public List<RemoteEvent> events(
            String providerKey, CalendarCredentials credentials, String calendarUrl, Collection<String> ids) {
        Map<String, RemoteEvent> events = eventsByUsername.getOrDefault(credentials.username(), Map.of());
        return ids.stream().filter(events::containsKey).map(events::get).toList();
    }
}
