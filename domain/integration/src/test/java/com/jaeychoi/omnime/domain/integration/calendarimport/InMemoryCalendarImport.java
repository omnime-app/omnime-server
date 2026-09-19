package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.support.common.DomainException;

/** 가져오기 시험이 함께 쓰는 대역들. 이 패키지의 시험만 쓴다. */
final class InMemoryCalendarImport {

    private InMemoryCalendarImport() {}

    static final class Accounts implements CalendarAccountRepository {

        final Map<UUID, CalendarAccount> stored = new LinkedHashMap<>();
        final Map<UUID, Instant> claims = new HashMap<>();
        final Map<UUID, Map<String, String>> skipped = new HashMap<>();

        @Override
        public Map<String, String> findSkippedEvents(UUID accountId) {
            return skipped.getOrDefault(accountId, Map.of());
        }

        @Override
        public void replaceSkippedEvents(UUID accountId, Map<String, String> events) {
            skipped.put(accountId, Map.copyOf(events));
        }

        @Override
        public Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey) {
            return stored.values().stream()
                    .filter(account -> account.userId().equals(userId)
                            && account.providerKey().equals(providerKey))
                    .findFirst();
        }

        @Override
        public List<CalendarAccount> findDue(Instant syncedBefore, int limit) {
            return stored.values().stream()
                    .filter(account -> account.status() == CalendarAccountStatus.CONNECTED)
                    .filter(account -> account.lastSyncedAt() == null
                            || account.lastSyncedAt().isBefore(syncedBefore))
                    .sorted(Comparator.comparing(
                            CalendarAccount::lastSyncedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .limit(limit)
                    .toList();
        }

        @Override
        public boolean tryClaim(UUID id, Instant now, Instant until) {
            Instant held = claims.get(id);
            if (held != null && held.isAfter(now)) {
                return false;
            }
            claims.put(id, until);
            return true;
        }

        @Override
        public void release(UUID id) {
            claims.remove(id);
        }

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

    static final class Links implements CalendarSyncLinkRepository {

        final Map<String, CalendarSyncLink> stored = new LinkedHashMap<>();

        @Override
        public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            return stored.values().stream()
                    .filter(link ->
                            link.userId().equals(userId) && link.providerKey().equals(providerKey))
                    .sorted(Comparator.comparing(CalendarSyncLink::externalEventId))
                    .toList();
        }

        @Override
        public void upsertAll(Collection<CalendarSyncLink> links) {
            for (CalendarSyncLink link : links) {
                String key = link.userId() + "|" + link.providerKey() + "|" + link.externalEventId();
                CalendarSyncLink existing = stored.get(key);
                stored.put(
                        key,
                        existing == null
                                ? link
                                : new CalendarSyncLink(
                                        existing.id(),
                                        link.userId(),
                                        link.providerKey(),
                                        link.connectionId(),
                                        link.externalCalendarId(),
                                        link.externalEventId(),
                                        link.scheduleId(),
                                        link.remoteVersion(),
                                        link.remoteUpdatedAt(),
                                        link.lastSyncedAt()));
            }
        }

        @Override
        public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {
            stored.values().removeIf(link -> link.userId().equals(userId) && ids.contains(link.id()));
        }

        @Override
        public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            stored.values()
                    .removeIf(link ->
                            link.userId().equals(userId) && link.providerKey().equals(providerKey));
        }

        @Override
        public void deleteAllByUserId(UUID userId) {
            stored.values().removeIf(link -> link.userId().equals(userId));
        }
    }

    /** 일정 대신 제목만 기억한다. 무엇을 만들고 고치고 지웠는지가 시험의 관심사다. */
    static final class Writer implements ImportedEventWriter {

        /** 이 제목의 이벤트는 일정 모델이 거절한 것처럼 군다. */
        static final String REJECTED_TITLE = "거절될 예약";

        final Map<UUID, String> titles = new LinkedHashMap<>();
        final List<String> calls = new ArrayList<>();

        @Override
        public UUID create(UUID userId, RemoteEvent event, ImportOrigin origin) {
            if (event.title().equals(REJECTED_TITLE)) {
                throw new DomainException("the schedule model refused this event");
            }
            UUID id = UUID.randomUUID();
            titles.put(id, event.title());
            calls.add("create " + event.id());
            return id;
        }

        @Override
        public Optional<UUID> update(UUID userId, UUID scheduleId, RemoteEvent event, ImportOrigin origin) {
            calls.add("update " + event.id());
            if (!titles.containsKey(scheduleId)) {
                return Optional.empty();
            }
            titles.put(scheduleId, event.title());
            return Optional.of(scheduleId);
        }

        @Override
        public void delete(UUID userId, UUID scheduleId) {
            calls.add("delete " + titles.get(scheduleId));
            titles.remove(scheduleId);
        }

        @Override
        public void deleteAll(UUID userId, String providerKey) {
            calls.add("deleteAll " + providerKey);
            titles.clear();
        }
    }
}
