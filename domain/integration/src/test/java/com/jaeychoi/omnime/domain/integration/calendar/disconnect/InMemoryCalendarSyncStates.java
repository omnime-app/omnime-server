package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 끄기 세대 대역. 사용자·제공자마다 한 행이고, 올리기는 없으면 1로 만든다. */
final class InMemoryCalendarSyncStates implements CalendarSyncStateRepository {

    private final Map<String, CalendarSyncState> stored = new HashMap<>();

    @Override
    public Optional<CalendarSyncState> find(UUID userId, String providerKey) {
        return Optional.ofNullable(stored.get(userId + "|" + providerKey));
    }

    @Override
    public CalendarSyncState advance(UUID userId, String providerKey, Instant disconnectedAt) {
        long generation =
                find(userId, providerKey).map(CalendarSyncState::generation).orElse(0L) + 1;
        CalendarSyncState advanced = new CalendarSyncState(userId, providerKey, generation, disconnectedAt);
        stored.put(userId + "|" + providerKey, advanced);
        return advanced;
    }
}
