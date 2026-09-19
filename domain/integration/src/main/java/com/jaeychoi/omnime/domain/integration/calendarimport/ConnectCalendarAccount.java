package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ImportCalendarNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * 외부 캘린더 계정을 붙이고 곧바로 한 번 가져온다. 같은 제공자에 이미 붙어 있으면 자격을 갈아 끼운다 —
 * 재연결이 필요해진 계정을 다시 이어 붙이는 경로가 이것이다.
 *
 * <p><b>저장하기 전에 자격을 확인한다.</b> 틀린 비밀번호를 저장해 두면 주기 워커가 그것으로 제공자를 계속
 * 두들기고, 그 사이 사용자는 "연결됨"을 본다. 캘린더 목록을 한 번 읽어 로그인과 가져올 캘린더를 함께
 * 확인한다.
 *
 * <p>첫 가져오기가 실패해도 연결은 성공이다. 원본에 잠깐 닿지 못한 것이라 다음 회차가 이어서 한다.
 */
@Slf4j
public class ConnectCalendarAccount {

    private final IntegrationProviderRepository providers;
    private final CalendarAccountRepository accounts;
    private final ExternalCalendarReader reader;
    private final SyncCalendarAccount sync;
    private final Map<String, CalendarImportSource> sources;
    private final Clock clock;

    public ConnectCalendarAccount(
            IntegrationProviderRepository providers,
            CalendarAccountRepository accounts,
            ExternalCalendarReader reader,
            SyncCalendarAccount sync,
            List<CalendarImportSource> sources,
            Clock clock) {
        this.providers = providers;
        this.accounts = accounts;
        this.reader = reader;
        this.sync = sync;
        this.sources = sources.stream()
                .collect(Collectors.toUnmodifiableMap(CalendarImportSource::providerKey, Function.identity()));
        this.clock = clock;
    }

    public CalendarAccount connect(UUID userId, String providerKey, CalendarCredentials credentials) {
        CalendarImportSource source = sources.get(providerKey);
        if (source == null) {
            throw new CalendarImportNotSupportedException(providerKey);
        }
        IntegrationProvider provider = providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);
        if (!provider.available()) {
            throw new IntegrationProviderNotAvailableException(providerKey);
        }

        List<RemoteCalendar> calendars = reader.calendars(providerKey, credentials);
        RemoteCalendar calendar =
                source.pick(calendars).orElseThrow(() -> new ImportCalendarNotFoundException(providerKey));
        Integer otherEvents = countOtherEvents(providerKey, credentials, calendars, calendar);

        Instant now = clock.instant();
        CalendarAccount account = accounts.save(accounts.findByUserIdAndProviderKey(userId, providerKey)
                .map(existing -> existing.reconnectedWith(credentials, calendar, otherEvents, now))
                .orElseGet(
                        () -> CalendarAccount.connect(userId, providerKey, credentials, calendar, otherEvents, now)));

        try {
            return sync.sync(account);
        } catch (ExternalCalendarUnavailableException unavailable) {
            log.warn("first calendar import failed: accountId={} reason={}", account.id(), unavailable.toString());
            return account;
        }
    }

    /**
     * 가져오지 않는 캘린더들의 일정 수. 그 캘린더까지 가져올지 판단할 숫자라 <b>수만 센다</b> — 주소와 버전만
     * 받고 본문은 받지 않는다. 세다 실패해도 연결은 막지 않는다. 비어 있는 값은 "세지 못함"이다.
     */
    private Integer countOtherEvents(
            String providerKey,
            CalendarCredentials credentials,
            List<RemoteCalendar> calendars,
            RemoteCalendar picked) {
        try {
            int count = 0;
            for (RemoteCalendar other : calendars) {
                if (!other.url().equals(picked.url())) {
                    count += reader.versions(providerKey, credentials, other.url())
                            .size();
                }
            }
            return count;
        } catch (ExternalCalendarUnavailableException unavailable) {
            log.info("could not count other calendars: provider={} reason={}", providerKey, unavailable.toString());
            return null;
        }
    }
}
