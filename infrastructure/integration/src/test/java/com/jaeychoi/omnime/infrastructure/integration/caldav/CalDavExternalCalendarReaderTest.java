package com.jaeychoi.omnime.infrastructure.integration.caldav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEventVersion;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;

/**
 * CalDAV 탐색과 이벤트 조회의 계약. 어느 주소에 무슨 메서드를 보내는지, 응답에서 무엇을 읽는지, 어떤
 * 실패를 "다시 연결해야 한다"로 읽는지를 고정한다 — 마지막 구분이 틀리면 네이버가 잠깐 흔들린 날 멀쩡한
 * 연결이 전부 재연결 필요로 떨어진다.
 */
class CalDavExternalCalendarReaderTest {

    private static final String BASE = "https://caldav.example.test/";
    private static final CalendarCredentials CREDENTIALS = new CalendarCredentials("omnime_user", "APPPW0RD1234");
    /** {@code omnime_user:APPPW0RD1234}의 Base64. */
    private static final String BASIC =
            "Basic %s".formatted(java.util.Base64.getEncoder().encodeToString("omnime_user:APPPW0RD1234".getBytes()));

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final CalDavExternalCalendarReader reader = new CalDavExternalCalendarReader(
            builder.build(),
            new CalDavProperties(Map.of(
                    "naver_calendar", new CalDavProperties.Server(URI.create(BASE), ZoneId.of("Asia/Seoul"), true))));

    @Test
    void discoversCalendarsThroughPrincipalAndHome() {
        expect(
                "PROPFIND",
                BASE,
                "0",
                multistatus(
                        """
                <d:response><d:href>/</d:href><d:propstat><d:prop>
                  <d:current-user-principal><d:href>/principals/users/omnime_user/</d:href></d:current-user-principal>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                """));
        expect(
                "PROPFIND",
                BASE + "principals/users/omnime_user/",
                "0",
                multistatus(
                        """
                <d:response><d:href>/principals/users/omnime_user/</d:href><d:propstat><d:prop>
                  <c:calendar-home-set><d:href>/calendars/omnime_user/</d:href></c:calendar-home-set>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                """));
        expect(
                "PROPFIND",
                BASE + "calendars/omnime_user/",
                "1",
                multistatus(
                        """
                <d:response><d:href>/calendars/omnime_user/</d:href><d:propstat><d:prop>
                  <d:resourcetype><d:collection/></d:resourcetype>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                <d:response><d:href>/calendars/omnime_user/personal/</d:href><d:propstat><d:prop>
                  <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>내 캘린더</d:displayname>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                <d:response><d:href>/calendars/omnime_user/booking/</d:href><d:propstat><d:prop>
                  <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>네이버 예약</d:displayname>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                """));

        List<RemoteCalendar> calendars = reader.calendars("naver_calendar", CREDENTIALS);

        server.verify();
        assertThat(calendars)
                .containsExactly(
                        new RemoteCalendar("/calendars/omnime_user/personal/", "내 캘린더"),
                        new RemoteCalendar("/calendars/omnime_user/booking/", "네이버 예약"));
    }

    /**
     * 네이버가 실제로 이렇게 답한다: calendar-query에 calendar-data를 청해도 etag만 온다(2026-09-19, 60건 전부).
     * 목록은 주소와 etag로만 쓴다.
     */
    @Test
    void listsAddressesAndEtagsWithoutBodies() {
        expect(
                "REPORT",
                BASE + "cal/booking/",
                "1",
                multistatus(
                        """
                <d:response><d:href>/cal/booking/</d:href><d:propstat><d:prop>
                  <d:getetag>"collection"</d:getetag></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                <d:response><d:href>/cal/booking/1.ics</d:href><d:propstat><d:prop>
                  <d:getetag>"e1"</d:getetag></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                <d:response><d:href>/cal/booking/2.ics</d:href><d:propstat><d:prop>
                  <d:getetag>"e2"</d:getetag></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                """));

        List<RemoteEventVersion> versions = reader.versions("naver_calendar", CREDENTIALS, "/cal/booking/");

        server.verify();
        assertThat(versions)
                .containsExactly(
                        new RemoteEventVersion("/cal/booking/1.ics", "\"e1\""),
                        new RemoteEventVersion("/cal/booking/2.ics", "\"e2\""));
    }

    @Test
    void fetchesBodiesWithMultigetAndFallsBackToGetForWhatItLeftOut() {
        expect(
                "REPORT",
                BASE + "cal/booking/",
                "1",
                multistatus(
                        """
                <d:response><d:href>/cal/booking/1.ics</d:href><d:propstat><d:prop>
                  <d:getetag>"e1"</d:getetag>
                  <c:calendar-data>BEGIN:VCALENDAR
                BEGIN:VEVENT
                UID:booking-1
                SUMMARY:OO헤어
                DTSTART;TZID=Asia/Seoul:20260927T140000
                DTEND;TZID=Asia/Seoul:20260927T150000
                END:VEVENT
                END:VCALENDAR</c:calendar-data>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                <d:response><d:href>/cal/booking/2.ics</d:href><d:propstat><d:prop>
                  <d:getetag>"e2"</d:getetag></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
                """));
        server.expect(requestTo(BASE + "cal/booking/2.ics"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BASIC))
                .andRespond(withSuccess(ics("XX치과"), MediaType.valueOf("text/calendar"))
                        .header("ETag", "\"e2\""));

        List<RemoteEvent> events = reader.events(
                "naver_calendar", CREDENTIALS, "/cal/booking/", List.of("/cal/booking/1.ics", "/cal/booking/2.ics"));

        server.verify();
        assertThat(events)
                .extracting(RemoteEvent::id, RemoteEvent::version, RemoteEvent::title)
                .containsExactly(
                        tuple("/cal/booking/1.ics", "\"e1\"", "OO헤어"), tuple("/cal/booking/2.ics", "\"e2\"", "XX치과"));
        assertThat(events.getFirst().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-27T14:00:00+09:00"));
    }

    @Test
    void aServerWithoutMultigetIsReadOneByOneAndVanishedOnesAreSkipped() {
        server.expect(requestTo(BASE + "cal/booking/")).andRespond(withStatus(HttpStatus.NOT_IMPLEMENTED));
        server.expect(requestTo(BASE + "cal/booking/1.ics"))
                .andRespond(withSuccess(ics("OO헤어"), MediaType.valueOf("text/calendar")));
        server.expect(requestTo(BASE + "cal/booking/2.ics")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        List<RemoteEvent> events = reader.events(
                "naver_calendar", CREDENTIALS, "/cal/booking/", List.of("/cal/booking/1.ics", "/cal/booking/2.ics"));

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.title()).isEqualTo("OO헤어");
            assertThat(event.version()).as("etag가 없으면 본문 해시").startsWith("sha256:");
        });
    }

    @Test
    void sendsTheApplicationPasswordInUpperCase() {
        server.expect(requestTo(BASE + "c/"))
                .andExpect(header("Authorization", BASIC))
                .andRespond(withStatus(HttpStatus.MULTI_STATUS)
                        .contentType(MediaType.APPLICATION_XML)
                        .body(multistatus("")));

        reader.versions("naver_calendar", new CalendarCredentials("omnime_user", "apppw0rd1234"), "/c/");

        server.verify();
    }

    @Test
    void unauthorizedMeansTheCredentialsWereRejected() {
        server.expect(requestTo(BASE)).andRespond(withUnauthorizedRequest());

        assertThatThrownBy(() -> reader.calendars("naver_calendar", CREDENTIALS))
                .isInstanceOf(CalendarCredentialsRejectedException.class);
    }

    @Test
    void serverErrorsAndRedirectsAreTemporaryNotRejections() {
        server.expect(requestTo(BASE + "c/")).andRespond(withServerError());

        assertThatThrownBy(() -> reader.versions("naver_calendar", CREDENTIALS, "/c/"))
                .isInstanceOf(ExternalCalendarUnavailableException.class);
    }

    @Test
    void aNonXmlAnswerIsTemporaryToo() {
        server.expect(requestTo(BASE + "c/"))
                .andRespond(withStatus(HttpStatus.MULTI_STATUS)
                        .contentType(MediaType.TEXT_HTML)
                        .body("<html>"));

        assertThatThrownBy(() -> reader.versions("naver_calendar", CREDENTIALS, "/c/"))
                .isInstanceOf(ExternalCalendarUnavailableException.class);
    }

    @Test
    void refusesExternalEntitiesInResponses() {
        server.expect(requestTo(BASE + "c/"))
                .andRespond(
                        withStatus(HttpStatus.MULTI_STATUS)
                                .contentType(MediaType.APPLICATION_XML)
                                .body(
                                        """
                                <?xml version="1.0"?>
                                <!DOCTYPE d [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                                <d:multistatus xmlns:d="DAV:"><d:response><d:href>&x;</d:href></d:response></d:multistatus>
                                """));

        assertThatThrownBy(() -> reader.versions("naver_calendar", CREDENTIALS, "/c/"))
                .isInstanceOf(ExternalCalendarUnavailableException.class);
    }

    @Test
    void unknownProvidersAreNotSupported() {
        assertThatThrownBy(() -> reader.calendars("apple_local", CREDENTIALS))
                .isInstanceOf(CalendarImportNotSupportedException.class);
    }

    private void expect(String httpMethod, String url, String depth, String body) {
        server.expect(requestTo(url))
                .andExpect(method(HttpMethod.valueOf(httpMethod)))
                .andExpect(header("Authorization", BASIC))
                .andExpect(header("Depth", depth))
                .andRespond(withStatus(HttpStatus.MULTI_STATUS)
                        .contentType(MediaType.APPLICATION_XML)
                        .body(body));
    }

    private static String ics(String title) {
        return """
                BEGIN:VCALENDAR
                BEGIN:VEVENT
                UID:x
                SUMMARY:%s
                DTSTART;TZID=Asia/Seoul:20260927T140000
                DTEND;TZID=Asia/Seoul:20260927T150000
                END:VEVENT
                END:VCALENDAR
                """
                .formatted(title);
    }

    private static String multistatus(String responses) {
        return """
                <?xml version="1.0" encoding="utf-8"?>
                <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
                %s
                </d:multistatus>
                """
                .formatted(responses);
    }
}
