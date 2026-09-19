package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarUnavailableException;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;

import lombok.RequiredArgsConstructor;

/**
 * CalDAV(RFC 4791)로 외부 캘린더를 읽는다. 쓰지 않는다.
 *
 * <p>캘린더 목록은 표준 탐색 세 걸음이다: 시작 주소에서 {@code current-user-principal} → 그 주소에서
 * {@code calendar-home-set} → 그 주소의 자식 중 {@code calendar} 자원. 서버마다 주소 모양이 달라 경로를
 * 짐작하지 않는다.
 *
 * <p>이벤트는 {@code calendar-query} REPORT 한 번으로 etag와 본문을 함께 받는다. 기간 필터를 걸지 않는다
 * — 원본에서 사라진 것을 알아내려면 전부를 봐야 한다({@link ExternalCalendarReader#events}).
 *
 * <p>인증은 HTTP Basic이다. 자격은 요청 헤더로만 나가고 로그에 남기지 않는다.
 */
@RequiredArgsConstructor
final class CalDavExternalCalendarReader implements ExternalCalendarReader {

    private static final HttpMethod PROPFIND = HttpMethod.valueOf("PROPFIND");
    private static final HttpMethod REPORT = HttpMethod.valueOf("REPORT");
    private static final MediaType XML = new MediaType("application", "xml", StandardCharsets.UTF_8);

    private static final String PRINCIPAL_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:current-user-principal/></d:prop></d:propfind>
            """;

    private static final String HOME_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:prop><c:calendar-home-set/></d:prop>
            </d:propfind>
            """;

    private static final String CALENDARS_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:displayname/></d:prop></d:propfind>
            """;

    private static final String EVENTS_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:prop><d:getetag/><c:calendar-data/></d:prop>
              <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT"/></c:comp-filter></c:filter>
            </c:calendar-query>
            """;

    private final RestClient http;
    private final CalDavProperties properties;

    @Override
    public List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials) {
        CalDavProperties.Server server = server(providerKey);
        URI base = server.baseUrl();

        URI principal = base.resolve(propfind(providerKey, credentials, base, "0", PRINCIPAL_QUERY).responses().stream()
                .flatMap(response -> response.propHref(MultiStatus.DAV, "current-user-principal").stream())
                .findFirst()
                .orElse(base.getPath()));
        URI home = base.resolve(propfind(providerKey, credentials, principal, "0", HOME_QUERY).responses().stream()
                .flatMap(response -> response.propHref(MultiStatus.CALDAV, "calendar-home-set").stream())
                .findFirst()
                .orElseThrow(() -> new ExternalCalendarUnavailableException(
                        "CalDAV server did not tell the calendar home: " + providerKey)));

        List<RemoteCalendar> calendars = new ArrayList<>();
        for (MultiStatus.Response response :
                propfind(providerKey, credentials, home, "1", CALENDARS_QUERY).responses()) {
            if (response.isCalendar()) {
                String name = response.propText(MultiStatus.DAV, "displayname").orElse(response.href());
                calendars.add(new RemoteCalendar(response.href(), name));
            }
        }
        return calendars;
    }

    @Override
    public List<RemoteEvent> events(String providerKey, CalendarCredentials credentials, String calendarUrl) {
        CalDavProperties.Server server = server(providerKey);
        URI calendar = server.baseUrl().resolve(calendarUrl);

        List<RemoteEvent> events = new ArrayList<>();
        for (MultiStatus.Response response : send(providerKey, credentials, REPORT, calendar, "1", EVENTS_QUERY)
                .responses()) {
            String body = response.propText(MultiStatus.CALDAV, "calendar-data").orElse(null);
            if (body == null) {
                continue;
            }
            String version = response.propText(MultiStatus.DAV, "getetag").orElseGet(() -> digest(body));
            events.addAll(ICalendarEvents.parse(body, version, response.href(), server.defaultTimezone()));
        }
        return events;
    }

    private CalDavProperties.Server server(String providerKey) {
        return properties.server(providerKey).orElseThrow(() -> new CalendarImportNotSupportedException(providerKey));
    }

    private MultiStatus propfind(
            String providerKey, CalendarCredentials credentials, URI target, String depth, String body) {
        return send(providerKey, credentials, PROPFIND, target, depth, body);
    }

    /**
     * 401·403은 자격 거절이다. 그 밖의 오류 응답과 연결 실패는 "지금은 닿지 않는다"로 올린다 — 둘을 섞으면
     * 네이버가 잠깐 흔들린 날 멀쩡한 연결이 전부 재연결 필요로 떨어진다.
     */
    private MultiStatus send(
            String providerKey,
            CalendarCredentials credentials,
            HttpMethod method,
            URI target,
            String depth,
            String body) {
        try {
            byte[] xml = http.method(method)
                    .uri(target)
                    .header(HttpHeaders.AUTHORIZATION, basic(credentials))
                    .header("Depth", depth)
                    .contentType(XML)
                    .body(body)
                    .retrieve()
                    .body(byte[].class);
            return MultiStatus.parse(xml == null ? new byte[0] : xml);
        } catch (RestClientResponseException e) {
            if (isRejection(e.getStatusCode())) {
                throw new CalendarCredentialsRejectedException(providerKey);
            }
            throw new ExternalCalendarUnavailableException(
                    "CalDAV request failed: " + providerKey + " " + method + " -> "
                            + e.getStatusCode().value(),
                    e);
        } catch (ResourceAccessException e) {
            throw new ExternalCalendarUnavailableException("CalDAV server unreachable: " + providerKey, e);
        }
    }

    private static boolean isRejection(HttpStatusCode status) {
        return status.value() == 401 || status.value() == 403;
    }

    private static String basic(CalendarCredentials credentials) {
        String pair = credentials.username() + ":" + credentials.password();
        return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
    }

    /** etag를 주지 않는 서버를 위한 대신값. 본문이 같으면 같은 값이라 "바뀌었나"를 똑같이 가른다. */
    private static String digest(String body) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
            return "sha256:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }
}
