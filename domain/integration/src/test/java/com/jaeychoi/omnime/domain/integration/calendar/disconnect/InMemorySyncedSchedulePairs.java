package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 짝 대역. 소유자와 제공자를 함께 든 행을 id 순으로 훑는다 — 실제 어댑터의 정렬과 같다. */
final class InMemorySyncedSchedulePairs implements SyncedSchedulePairs {

    record Row(UUID userId, String providerKey, Pair pair) {}

    final List<Row> rows = new ArrayList<>();

    UUID add(UUID userId, String providerKey, String externalEventId, boolean imported, boolean shared) {
        UUID scheduleId = UUID.randomUUID();
        rows.add(new Row(userId, providerKey, new Pair(scheduleId, externalEventId, imported, shared)));
        return scheduleId;
    }

    @Override
    public List<Pair> page(UUID userId, String providerKey, Optional<UUID> after, int limit) {
        return rows.stream()
                .filter(row -> row.userId().equals(userId) && row.providerKey().equals(providerKey))
                .map(Row::pair)
                .sorted(Comparator.comparing(Pair::scheduleId))
                .filter(pair ->
                        after.map(id -> pair.scheduleId().compareTo(id) > 0).orElse(true))
                .limit(limit)
                .toList();
    }
}
