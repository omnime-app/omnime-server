package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEventVersion;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;

import lombok.RequiredArgsConstructor;

/**
 * CalDAV(RFC 4791)로 외부 캘린더를 읽는다. 쓰지 않는다.
 *
 * <p>캘린더 목록은 표준 탐색 세 걸음이다: 시작 주소에서 {@code current-user-principal} → 그 주소에서
 * {@code calendar-home-set} → 그 주소의 자식 중 {@code calendar} 자원. 서버마다 주소 모양이 달라 경로를
 * 짐작하지 않는다.
 *
 * <p>이벤트는 두 걸음이다. {@code calendar-query} REPORT로 전부의 주소와 etag를 받고(기간 필터 없음 —
 * 사라진 것을 알아내려면 전부를 봐야 한다), 필요한 것만 {@code calendar-multiget}으로 묶어 본문을 받는다.
 * <b>네이버는 calendar-query에 본문을 싣지 않는다</b>(2026-09-19 실제 계정: 60건 전부 본문 없음). multiget도
 * 본문을 주지 않는 리소스는 GET으로 하나씩 받는다.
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

    private static final String VERSIONS_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:prop><d:getetag/></d:prop>
              <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT"/></c:comp-filter></c:filter>
            </c:calendar-query>
            """;

    private static final String MULTIGET_QUERY =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <c:calendar-multiget xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:prop><d:getetag/><c:calendar-data/></d:prop>
            %s</c:calendar-multiget>
            """;

    /** multiget 한 번에 묻는 리소스 수. 요청 본문이 수 KB에 머물고, 첫 동기화의 수백 건도 몇 번이면 끝난다. */
    private static final int MULTIGET_BATCH = 50;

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
    public List<RemoteEventVersion> versions(String providerKey, CalendarCredentials credentials, String calendarUrl) {
        CalDavProperties.Server server = server(providerKey);
        URI calendar = server.baseUrl().resolve(calendarUrl);

        List<RemoteEventVersion> versions = new ArrayList<>();
        for (MultiStatus.Response response : send(providerKey, credentials, REPORT, calendar, "1", VERSIONS_QUERY)
                .responses()) {
            // 캘린더 자신이 응답에 끼는 서버가 있다. 이벤트는 캘린더 주소 밑의 리소스뿐이다.
            if (response.href().isEmpty() || calendar.getPath().equals(response.href())) {
                continue;
            }
            response.propText(MultiStatus.DAV, "getetag")
                    .ifPresent(etag -> versions.add(new RemoteEventVersion(response.href(), etag)));
        }
        return versions;
    }

    /**
     * multiget으로 묶어 받고, 본문이 오지 않은 것만 GET으로 하나씩 받는다. multiget을 받지 않는 서버(4xx)면
     * 전부 GET이다. 그 사이 사라진 리소스(404)는 결과에서 빠진다.
     */
    @Override
    public List<RemoteEvent> events(
            String providerKey, CalendarCredentials credentials, String calendarUrl, Collection<String> ids) {
        CalDavProperties.Server server = server(providerKey);
        URI calendar = server.baseUrl().resolve(calendarUrl);
        List<String> wanted = List.copyOf(new LinkedHashSet<>(ids));

        List<RemoteEvent> events = new ArrayList<>();
        Set<String> answered = new HashSet<>();
        for (int from = 0; from < wanted.size(); from += MULTIGET_BATCH) {
            List<String> batch = wanted.subList(from, Math.min(from + MULTIGET_BATCH, wanted.size()));
            for (MultiStatus.Response response : multiget(providerKey, credentials, calendar, batch)) {
                String body =
                        response.propText(MultiStatus.CALDAV, "calendar-data").orElse(null);
                if (body == null || !batch.contains(response.href())) {
                    continue;
                }
                answered.add(response.href());
                String version = response.propText(MultiStatus.DAV, "getetag").orElseGet(() -> digest(body));
                ICalendarEvents.parse(body, response.href(), version, server.defaultTimezone())
                        .ifPresent(events::add);
            }
        }
        for (String id : wanted) {
            if (!answered.contains(id)) {
                fetchOne(providerKey, credentials, server, id).ifPresent(events::add);
            }
        }
        return events;
    }

    /** multiget을 받지 않는 서버면 빈 목록이다. 그러면 전부 GET으로 넘어간다. 자격 거절은 그대로 올린다. */
    private List<MultiStatus.Response> multiget(
            String providerKey, CalendarCredentials credentials, URI calendar, List<String> hrefs) {
        StringBuilder refs = new StringBuilder();
        for (String href : hrefs) {
            refs.append("  <d:href>").append(escapeXml(href)).append("</d:href>\n");
        }
        try {
            return send(providerKey, credentials, REPORT, calendar, "1", MULTIGET_QUERY.formatted(refs))
                    .responses();
        } catch (ExternalCalendarUnavailableException unsupported) {
            // 지원하지 않는다는 답은 4xx(400·403·405 등)이거나 501이다. 그 밖의 5xx는 서버가 흔들린 것이다.
            if (unsupported.getCause() instanceof RestClientResponseException response
                    && (response.getStatusCode().is4xxClientError()
                            || response.getStatusCode().value() == 501)) {
                return List.of();
            }
            throw unsupported;
        }
    }

    private Optional<RemoteEvent> fetchOne(
            String providerKey, CalendarCredentials credentials, CalDavProperties.Server server, String href) {
        try {
            ResponseEntity<byte[]> response = http.get()
                    .uri(server.baseUrl().resolve(href))
                    .header(HttpHeaders.AUTHORIZATION, basic(server, credentials))
                    .retrieve()
                    .toEntity(byte[].class);
            byte[] bytes = response.getBody();
            if (bytes == null) {
                return Optional.empty();
            }
            // iCalendar의 문자셋은 UTF-8로 정해져 있다(RFC 5545 3.1.4). 헤더의 문자셋 표기에 기대지 않는다.
            String body = new String(bytes, StandardCharsets.UTF_8);
            String version =
                    Optional.ofNullable(response.getHeaders().getETag()).orElseGet(() -> digest(body));
            return ICalendarEvents.parse(body, href, version, server.defaultTimezone());
        } catch (RestClientResponseException e) {
            if (isRejection(e.getStatusCode())) {
                throw new CalendarCredentialsRejectedException(providerKey);
            }
            if (e.getStatusCode().value() == 404 || e.getStatusCode().value() == 410) {
                return Optional.empty();
            }
            throw new ExternalCalendarUnavailableException(
                    "CalDAV GET failed: " + providerKey + " -> "
                            + e.getStatusCode().value(),
                    e);
        } catch (ResourceAccessException e) {
            throw new ExternalCalendarUnavailableException("CalDAV server unreachable: " + providerKey, e);
        }
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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
                    .header(HttpHeaders.AUTHORIZATION, basic(server(providerKey), credentials))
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

    /**
     * 네이버의 애플리케이션 비밀번호는 영문 대문자와 숫자 12자리이고 대소문자를 가린다. 소문자로 옮겨 적은
     * 사용자도 통과하도록 설정이 켠 제공자에서는 대문자로 바꿔 보낸다.
     */
    private static String basic(CalDavProperties.Server server, CalendarCredentials credentials) {
        String password =
                server.uppercasePassword() ? credentials.password().toUpperCase(Locale.ROOT) : credentials.password();
        String pair = credentials.username() + ":" + password;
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
