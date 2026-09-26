package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 짝 대역. 소유자와 제공자를 함께 든 행을 id 순으로 훑고, 정리는 실제 어댑터와 같은 규칙으로 한다 — 가져온 사본과 목록에 든
 * 짝은 지우고 나머지는 짝을 푼다. 짝을 푼 일정은 {@link #unpaired}로 옮긴다.
 */
final class InMemorySyncedSchedulePairs implements SyncedSchedulePairs {

    record Row(UUID userId, String providerKey, Pair pair) {}

    final List<Row> rows = new ArrayList<>();
    final List<UUID> unpaired = new ArrayList<>();
    final List<UUID> deleted = new ArrayList<>();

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

    @Override
    public Release release(UUID userId, String providerKey, Collection<UUID> importedScheduleIds) {
        List<Pair> paired = page(userId, providerKey, Optional.empty(), Integer.MAX_VALUE);
        List<Pair> doomed = paired.stream()
                .filter(pair -> pair.imported() || importedScheduleIds.contains(pair.scheduleId()))
                .toList();
        rows.removeIf(row -> paired.contains(row.pair()));
        doomed.forEach(pair -> deleted.add(pair.scheduleId()));
        paired.stream().filter(pair -> !doomed.contains(pair)).forEach(pair -> unpaired.add(pair.scheduleId()));
        return new Release(
                doomed.size(),
                (int) doomed.stream().filter(Pair::shared).count(),
                paired.size() - doomed.size(),
                paired.stream().map(Pair::scheduleId).toList());
    }
}
