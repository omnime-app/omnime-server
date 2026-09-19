package com.jaeychoi.omnime.domain.integration.calendarimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarAccountNotFoundException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;

class SyncCalendarAccountTest {

    private static final Instant NOW = Instant.parse("2026-09-19T12:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final String NAVER = "naver_calendar";

    private final InMemoryCalendarImport.Accounts accounts = new InMemoryCalendarImport.Accounts();
    private final InMemoryCalendarImport.Links links = new InMemoryCalendarImport.Links();
    private final InMemoryCalendarImport.Writer writer = new InMemoryCalendarImport.Writer();
    private final List<RemoteEvent> remote = new ArrayList<>();
    private final List<String> fetched = new ArrayList<>();
    private boolean rejectCredentials;

    private final ExternalCalendarReader reader = new ExternalCalendarReader() {
        @Override
        public List<RemoteCalendar> calendars(String providerKey, CalendarCredentials credentials) {
            return List.of();
        }

        @Override
        public List<RemoteEventVersion> versions(
                String providerKey, CalendarCredentials credentials, String calendarUrl) {
            if (rejectCredentials) {
                throw new CalendarCredentialsRejectedException(providerKey);
            }
            return remote.stream()
                    .map(event -> new RemoteEventVersion(event.id(), event.version()))
                    .toList();
        }

        @Override
        public List<RemoteEvent> events(
                String providerKey, CalendarCredentials credentials, String calendarUrl, Collection<String> ids) {
            fetched.addAll(ids);
            return remote.stream().filter(event -> ids.contains(event.id())).toList();
        }
    };

    private final SyncCalendarAccount sync = new SyncCalendarAccount(
            accounts,
            links,
            reader,
            writer,
            Duration.ofMinutes(5),
            Duration.ofMinutes(1),
            Duration.ofDays(30),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void newEventsBecomeSchedulesAndAreLinkedByUid() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        remote.add(event("uid-2", "v1", "XX치과"));

        CalendarAccount synced = sync.sync(account);

        assertThat(writer.titles.values()).containsExactlyInAnyOrder("OO헤어", "XX치과");
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER))
                .extracting(CalendarSyncLink::externalEventId, CalendarSyncLink::remoteVersion)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("uid-1", "v1"),
                        org.assertj.core.groups.Tuple.tuple("uid-2", "v1"));
        assertThat(synced.lastSyncedAt()).isEqualTo(NOW);
    }

    @Test
    void unchangedEventsAreLeftAloneAndChangedOnesFollowTheOriginal() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        remote.add(event("uid-2", "v1", "XX치과"));
        sync.sync(account);
        writer.calls.clear();

        remote.set(1, event("uid-2", "v2", "XX치과 (시간 변경)"));
        sync.sync(account);

        assertThat(writer.calls).containsExactly("update uid-2");
        assertThat(writer.titles.values()).containsExactlyInAnyOrder("OO헤어", "XX치과 (시간 변경)");
    }

    @Test
    void onlyNewOrChangedEventsHaveTheirBodiesFetched() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        remote.add(event("uid-2", "v1", "XX치과"));
        sync.sync(account);
        fetched.clear();

        remote.set(1, event("uid-2", "v2", "XX치과 (시간 변경)"));
        remote.add(event("uid-3", "v1", "OO식당"));
        sync.sync(account);

        assertThat(fetched).containsExactlyInAnyOrder("uid-2", "uid-3");
    }

    @Test
    void aCancelledEventSeenForTheFirstTimeIsNotImported() {
        CalendarAccount account = connected();
        remote.add(cancelled("uid-1"));

        sync.sync(account);

        assertThat(writer.calls).isEmpty();
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER)).isEmpty();
    }

    @Test
    void reservationsOlderThanTheLookbackAreNotImportedNorFetchedAgain() {
        CalendarAccount account = connected();
        remote.add(eventOn("old", "v1", "2023년 미용실", "2023-08-19T10:00:00+09:00"));
        remote.add(eventOn("recent", "v1", "지난주 치과", "2026-09-12T10:00:00+09:00"));

        sync.sync(account);
        fetched.clear();
        sync.sync(account);

        assertThat(writer.titles.values()).containsExactly("지난주 치과");
        assertThat(fetched).as("건너뛴 예약은 버전이 그대로면 다시 받지 않는다").isEmpty();
        assertThat(accounts.findSkippedEvents(account.id())).containsOnlyKeys("old");
    }

    @Test
    void aSkippedReservationMovedIntoTheWindowIsImported() {
        CalendarAccount account = connected();
        remote.add(eventOn("old", "v1", "미용실", "2023-08-19T10:00:00+09:00"));
        sync.sync(account);

        remote.set(0, eventOn("old", "v2", "미용실", "2026-10-02T10:00:00+09:00"));
        sync.sync(account);

        assertThat(writer.titles.values()).containsExactly("미용실");
        assertThat(accounts.findSkippedEvents(account.id())).isEmpty();
    }

    @Test
    void anImportedReservationKeepsFollowingTheOriginalAfterItAgesOut() {
        CalendarAccount account = connected();
        remote.add(eventOn("r", "v1", "미용실", "2026-09-12T10:00:00+09:00"));
        sync.sync(account);
        writer.calls.clear();

        remote.set(0, eventOn("r", "v2", "미용실 (메모 수정)", "2026-08-01T10:00:00+09:00"));
        sync.sync(account);

        assertThat(writer.calls).containsExactly("update r");
        remote.clear();
        sync.sync(account);
        assertThat(writer.titles).as("기간과 무관하게 원본에서 사라지면 지운다").isEmpty();
    }

    @Test
    void aSkippedReservationThatDisappearsIsForgotten() {
        CalendarAccount account = connected();
        remote.add(eventOn("old", "v1", "미용실", "2023-08-19T10:00:00+09:00"));
        sync.sync(account);

        remote.clear();
        sync.sync(account);

        assertThat(accounts.findSkippedEvents(account.id())).isEmpty();
    }

    @Test
    void eventsThatDisappearOrAreCancelledAreRemoved() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        remote.add(event("uid-2", "v1", "XX치과"));
        sync.sync(account);
        writer.calls.clear();

        remote.clear();
        remote.add(cancelled("uid-2"));
        sync.sync(account);

        assertThat(writer.calls).containsExactlyInAnyOrder("delete OO헤어", "delete XX치과");
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER)).isEmpty();
    }

    @Test
    void aScheduleThatVanishedMeanwhileIsCreatedAgain() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        sync.sync(account);
        writer.titles.clear();

        remote.set(0, event("uid-1", "v2", "OO헤어"));
        sync.sync(account);

        assertThat(writer.titles.values()).containsExactly("OO헤어");
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::scheduleId)
                .isEqualTo(writer.titles.keySet().iterator().next());
    }

    @Test
    void anEventTheScheduleModelRefusesIsSkippedWithoutStoppingTheRest() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", InMemoryCalendarImport.Writer.REJECTED_TITLE));
        remote.add(event("uid-2", "v1", "XX치과"));

        CalendarAccount synced = sync.sync(account);

        assertThat(writer.titles.values()).containsExactly("XX치과");
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("uid-2");
        assertThat(synced.lastSyncedAt()).isEqualTo(NOW);
    }

    @Test
    void rejectedCredentialsLeaveTheAccountNeedingReconnectAndTouchNothing() {
        CalendarAccount account = connected();
        rejectCredentials = true;

        CalendarAccount result = sync.sync(account);

        assertThat(result.status()).isEqualTo(CalendarAccountStatus.NEEDS_RECONNECT);
        assertThat(accounts.stored.get(account.id()).status()).isEqualTo(CalendarAccountStatus.NEEDS_RECONNECT);
        assertThat(writer.calls).isEmpty();
    }

    @Test
    void anAccountAlreadyBeingSyncedIsSkipped() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        accounts.tryClaim(account.id(), NOW, NOW.plusSeconds(60));

        sync.sync(account);

        assertThat(writer.calls).isEmpty();
    }

    @Test
    void disconnectingDuringASyncCleansUpWhatThatSyncCreated() {
        CalendarAccount account = connected();
        remote.add(event("uid-1", "v1", "OO헤어"));
        accounts.deleteById(account.id());

        sync.sync(account);

        assertThat(writer.calls).containsExactly("create uid-1", "deleteAll " + NAVER);
        assertThat(links.findAllByUserIdAndProviderKey(USER, NAVER)).isEmpty();
    }

    @Test
    void syncNowDoesNotCallTheProviderAgainRightAfterASync() {
        CalendarAccount account = connected();
        accounts.save(account.syncedAt(NOW.minusSeconds(30)));
        remote.add(event("uid-1", "v1", "OO헤어"));

        sync.syncNow(USER, NAVER);

        assertThat(writer.calls).isEmpty();
    }

    @Test
    void syncNowWithoutAnAccountIsNotFound() {
        assertThatThrownBy(() -> sync.syncNow(USER, NAVER)).isInstanceOf(CalendarAccountNotFoundException.class);
    }

    private CalendarAccount connected() {
        return accounts.save(CalendarAccount.connect(
                USER,
                NAVER,
                new CalendarCredentials("omnime_user", "app-password"),
                new RemoteCalendar("/calendar/booking/", "네이버 예약"),
                null,
                NOW.minus(Duration.ofDays(1))));
    }

    private static RemoteEvent event(String uid, String version, String title) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-27T14:00:00+09:00");
        return new RemoteEvent(uid, version, title, null, null, start, start.plusHours(1), false, "Asia/Seoul", false);
    }

    private static RemoteEvent eventOn(String id, String version, String title, String start) {
        OffsetDateTime startAt = OffsetDateTime.parse(start);
        return new RemoteEvent(
                id, version, title, null, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", false);
    }

    private static RemoteEvent cancelled(String uid) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-27T14:00:00+09:00");
        return new RemoteEvent(uid, "v9", "취소됨", null, null, start, start.plusHours(1), false, "Asia/Seoul", true);
    }
}
