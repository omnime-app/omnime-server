package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.disconnect.SyncedSchedulePairs;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;

import lombok.RequiredArgsConstructor;

/**
 * {@code domain:integration}의 캘린더 동기화 끄기가 일정의 짝을 읽고 푸는 자리. 일정은 {@code domain:schedule}의 것이라 두
 * 도메인을 함께 아는 여기서 옮겨 담는다.
 */
@RequiredArgsConstructor
final class OwnedSyncedSchedulePairs implements SyncedSchedulePairs {

    private final ExternalCalendarPairs pairs;

    @Override
    public List<Pair> page(UUID userId, String providerKey, Optional<UUID> after, int limit) {
        return pairs.page(userId, providerKey, after, limit).stream()
                .map(pair -> new Pair(pair.scheduleId(), pair.eventId(), pair.imported(), pair.shared()))
                .toList();
    }

    @Override
    public Release release(UUID userId, String providerKey, Collection<UUID> importedScheduleIds) {
        ExternalCalendarPairs.Release release = pairs.release(userId, providerKey, importedScheduleIds);
        return new Release(release.deleted(), release.deletedShared(), release.unpaired(), release.pairedScheduleIds());
    }
}
