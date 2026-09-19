package com.jaeychoi.omnime.domain.integration.calendarimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ImportCalendarNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

class ConnectCalendarAccountTest {

    private static final Instant NOW = Instant.parse("2026-09-19T12:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final String NAVER = "naver_calendar";

    private final InMemoryCalendarImport.Accounts accounts = new InMemoryCalendarImport.Accounts();
    private final InMemoryCalendarImport.Links links = new InMemoryCalendarImport.Links();
    private final InMemoryCalendarImport.Writer writer = new InMemoryCalendarImport.Writer();
    private List<RemoteCalendar> calendars = List.of(
            new RemoteCalendar("/calendar/personal/", "내 캘린더"), new RemoteCalendar("/calendar/booking/", "네이버 예약"));
    private String acceptedPassword = "abcdefghijklmnop";

    private final ExternalCalendarReader reader = new ExternalCalendarReader() {
        @Override
        public List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials) {
            if (!credentials.password().equals(acceptedPassword)) {
                throw new CalendarCredentialsRejectedException(providerKey);
            }
            return calendars;
        }

        @Override
        public List<RemoteEventVersion> versions(
                String providerKey, CalendarCredentials credentials, String calendarUrl) {
            return calendarUrl.equals("/calendar/personal/")
                    ? List.of(new RemoteEventVersion("/p/1.ics", "e1"), new RemoteEventVersion("/p/2.ics", "e2"))
                    : List.of();
        }

        @Override
        public List<RemoteEvent> events(
                String providerKey, CalendarCredentials credentials, String calendarUrl, Collection<String> ids) {
            return List.of();
        }
    };

    private final IntegrationProviderRepository providers = new IntegrationProviderRepository() {
        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return List.of();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.of(new IntegrationProvider(
                    key, IntegrationProviderKind.CALENDAR, "네이버 예약", null, true, null, null, 20));
        }
    };

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final SyncCalendarAccount sync = new SyncCalendarAccount(
            accounts, links, reader, writer, Duration.ofMinutes(5), Duration.ofMinutes(1), Duration.ofDays(30), clock);
    private final ConnectCalendarAccount connect = new ConnectCalendarAccount(
            providers, accounts, reader, sync, List.of(new CalendarImportSource(NAVER, List.of("예약"))), clock);

    @Test
    void picksTheBookingCalendarAndSyncsRightAway() {
        CalendarAccount account =
                connect.connect(USER, NAVER, new CalendarCredentials(" omnime_user ", "abcd efgh ijkl mnop"));

        assertThat(account.calendarUrl()).isEqualTo("/calendar/booking/");
        assertThat(account.calendarName()).isEqualTo("네이버 예약");
        assertThat(account.username()).isEqualTo("omnime_user");
        assertThat(account.lastSyncedAt()).isEqualTo(NOW);
        assertThat(account.otherCalendarEventCount())
                .as("가져오지 않는 캘린더의 일정은 수만 센다")
                .isEqualTo(2);
    }

    @Test
    void rejectedCredentialsAreNotSaved() {
        assertThatThrownBy(() -> connect.connect(USER, NAVER, new CalendarCredentials("omnime_user", "login-password")))
                .isInstanceOf(CalendarCredentialsRejectedException.class);
        assertThat(accounts.stored).isEmpty();
    }

    @Test
    void anAccountWithoutABookingCalendarIsReportedSeparately() {
        calendars = List.of(new RemoteCalendar("/calendar/personal/", "내 캘린더"));

        assertThatThrownBy(() -> connect.connect(USER, NAVER, new CalendarCredentials("omnime_user", acceptedPassword)))
                .isInstanceOf(ImportCalendarNotFoundException.class);
        assertThat(accounts.stored).isEmpty();
    }

    @Test
    void reconnectingKeepsTheSameAccount() {
        CalendarAccount first = connect.connect(USER, NAVER, new CalendarCredentials("omnime_user", acceptedPassword));
        accounts.markNeedsReconnect(first.id());
        acceptedPassword = "ponmlkjihgfedcba";

        CalendarAccount second = connect.connect(USER, NAVER, new CalendarCredentials("omnime_user", acceptedPassword));

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.status()).isEqualTo(CalendarAccountStatus.CONNECTED);
        assertThat(second.password()).isEqualTo("ponmlkjihgfedcba");
    }

    @Test
    void providersTheServerDoesNotImportFromAreRefused() {
        assertThatThrownBy(() -> connect.connect(USER, "apple_local", new CalendarCredentials("a", "b")))
                .isInstanceOf(CalendarImportNotSupportedException.class);
    }

    @Test
    void disconnectingRemovesImportsLinksAndTheStoredPassword() {
        connect.connect(USER, NAVER, new CalendarCredentials("omnime_user", acceptedPassword));

        new DisconnectCalendarAccount(accounts, links, writer).disconnect(USER, NAVER);

        assertThat(accounts.stored).isEmpty();
        assertThat(writer.calls).contains("deleteAll " + NAVER);
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER)).isEmpty();
    }

    @Test
    void credentialsNeverPrintThePassword() {
        assertThat(new CalendarCredentials("omnime_user", "secret-value").toString())
                .doesNotContain("secret-value");
    }
}
