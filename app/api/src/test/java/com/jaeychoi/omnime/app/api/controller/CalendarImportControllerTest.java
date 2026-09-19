package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportSource;
import com.jaeychoi.omnime.domain.integration.calendarimport.ConnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.DisconnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;
import com.jaeychoi.omnime.domain.integration.calendarimport.GetCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.ImportOrigin;
import com.jaeychoi.omnime.domain.integration.calendarimport.ImportedEventWriter;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEventVersion;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

/**
 * 네이버 예약 연결 API의 HTTP 계약. 설정 › 동기화 설정 화면이 이 순서로 부른다 — 상태를 읽고, 연결하고,
 * 지금 가져오고, 끊는다. 앱이 문구를 가르는 오류 코드와, 비밀번호가 응답에 나가지 않는 것을 고정한다.
 */
class CalendarImportControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-19T12:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String APP_PASSWORD = "abcdefghijklmnop";

    private final Accounts accounts = new Accounts();
    private final NoLinks links = new NoLinks();
    private final NoWriter writer = new NoWriter();
    private boolean naverDown;

    private final ExternalCalendarReader reader = new ExternalCalendarReader() {
        @Override
        public List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials) {
            if (naverDown) {
                throw new ExternalCalendarUnavailableException("CalDAV server unreachable: " + providerKey);
            }
            if (!credentials.password().equals(APP_PASSWORD)) {
                throw new CalendarCredentialsRejectedException(providerKey);
            }
            return credentials.username().equals("no_booking")
                    ? List.of(new RemoteCalendar("/c/personal/", "내 캘린더"))
                    : List.of(new RemoteCalendar("/c/booking/", "네이버 예약"));
        }

        @Override
        public List<RemoteEventVersion> versions(
                String providerKey, CalendarCredentials credentials, String calendarUrl) {
            return List.of();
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
            return Optional.of(
                    new IntegrationProvider(key, IntegrationProviderKind.CALENDAR, key, null, true, null, null, 0));
        }
    };

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final SyncCalendarAccount sync = new SyncCalendarAccount(
            accounts, links, reader, writer, Duration.ofMinutes(5), Duration.ofMinutes(1), Duration.ofDays(30), clock);
    private final CalendarImportController controller = new CalendarImportController(
            new GetCalendarAccount(accounts),
            new ConnectCalendarAccount(
                    providers,
                    accounts,
                    reader,
                    sync,
                    List.of(new CalendarImportSource("naver_calendar", List.of("예약"))),
                    clock),
            sync,
            new DisconnectCalendarAccount(accounts, links, writer));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void notConnectedYetIsNotFoundWithACode() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/accounts/naver_calendar"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CALENDAR_ACCOUNT_NOT_FOUND"));
    }

    @Test
    void connectsAndNeverEchoesThePassword() throws Exception {
        mockMvc.perform(connect("omnime_user", "abcd efgh ijkl mnop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerKey").value("naver_calendar"))
                .andExpect(jsonPath("$.username").value("omnime_user"))
                .andExpect(jsonPath("$.calendarName").value("네이버 예약"))
                .andExpect(jsonPath("$.status").value("CONNECTED"))
                .andExpect(jsonPath("$.lastSyncedAt").value("2026-09-19T12:00:00Z"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(content().string(Matchers.not(Matchers.containsString(APP_PASSWORD))));

        mockMvc.perform(get("/v1/calendar-sync/accounts/naver_calendar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONNECTED"));
    }

    @Test
    void rejectedCredentialsAndMissingBookingCalendarAreToldApart() throws Exception {
        mockMvc.perform(connect("omnime_user", "naver-login-password"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CALENDAR_CREDENTIALS_REJECTED"));

        mockMvc.perform(connect("no_booking", APP_PASSWORD))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IMPORT_CALENDAR_NOT_FOUND"));
    }

    @Test
    void naverBeingDownIsABadGatewayAndNothingIsSaved() throws Exception {
        naverDown = true;

        mockMvc.perform(connect("omnime_user", APP_PASSWORD))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("CALENDAR_UNAVAILABLE"));
        mockMvc.perform(get("/v1/calendar-sync/accounts/naver_calendar")).andExpect(status().isNotFound());
    }

    @Test
    void providersTheServerDoesNotImportFromAreABadRequest() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/accounts/apple_local")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a\",\"password\":\"b\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void syncsNowAndDisconnects() throws Exception {
        mockMvc.perform(connect("omnime_user", APP_PASSWORD)).andExpect(status().isOk());

        mockMvc.perform(post("/v1/calendar-sync/accounts/naver_calendar/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONNECTED"));
        mockMvc.perform(delete("/v1/calendar-sync/accounts/naver_calendar")).andExpect(status().isNoContent());
        mockMvc.perform(get("/v1/calendar-sync/accounts/naver_calendar")).andExpect(status().isNotFound());
    }

    @Test
    void aBlankPasswordIsABadRequest() throws Exception {
        mockMvc.perform(connect("omnime_user", " ")).andExpect(status().isBadRequest());
    }

    private static org.springframework.test.web.servlet.RequestBuilder connect(String username, String password) {
        return put("/v1/calendar-sync/accounts/naver_calendar")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password));
    }

    private static final class Accounts implements CalendarAccountRepository {

        private final Map<UUID, CalendarAccount> stored = new LinkedHashMap<>();

        @Override
        public Map<String, String> findSkippedEvents(UUID accountId) {
            return Map.of();
        }

        @Override
        public void replaceSkippedEvents(UUID accountId, Map<String, String> skipped) {}

        @Override
        public Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey) {
            return stored.values().stream()
                    .filter(account -> account.userId().equals(userId)
                            && account.providerKey().equals(providerKey))
                    .findFirst();
        }

        @Override
        public List<CalendarAccount> findDue(Instant syncedBefore, int limit) {
            return List.of();
        }

        @Override
        public boolean tryClaim(UUID id, Instant now, Instant until) {
            return true;
        }

        @Override
        public void release(UUID id) {}

        @Override
        public CalendarAccount save(CalendarAccount account) {
            stored.put(account.id(), account);
            return account;
        }

        @Override
        public Optional<CalendarAccount> markSynced(UUID id, Instant syncedAt) {
            return Optional.ofNullable(stored.computeIfPresent(id, (key, account) -> account.syncedAt(syncedAt)));
        }

        @Override
        public Optional<CalendarAccount> markNeedsReconnect(UUID id) {
            return Optional.ofNullable(stored.computeIfPresent(id, (key, account) -> account.needingReconnect()));
        }

        @Override
        public void deleteById(UUID id) {
            stored.remove(id);
        }

        @Override
        public void deleteAllByUserId(UUID userId) {
            stored.values().removeIf(account -> account.userId().equals(userId));
        }
    }

    private static final class NoLinks implements CalendarSyncLinkRepository {

        @Override
        public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            return List.of();
        }

        @Override
        public void upsertAll(Collection<CalendarSyncLink> links) {}

        @Override
        public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {}

        @Override
        public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {}

        @Override
        public void deleteAllByUserId(UUID userId) {}
    }

    private static final class NoWriter implements ImportedEventWriter {

        @Override
        public UUID create(UUID userId, RemoteEvent event, ImportOrigin origin) {
            return UUID.randomUUID();
        }

        @Override
        public Optional<UUID> update(UUID userId, UUID scheduleId, RemoteEvent event, ImportOrigin origin) {
            return Optional.of(scheduleId);
        }

        @Override
        public void delete(UUID userId, UUID scheduleId) {}

        @Override
        public void deleteAll(UUID userId, String providerKey) {}
    }
}
