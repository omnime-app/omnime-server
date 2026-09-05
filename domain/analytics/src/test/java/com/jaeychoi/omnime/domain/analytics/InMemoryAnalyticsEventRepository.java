package com.jaeychoi.omnime.domain.analytics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 저장된 것을 그대로 들고 있는 대역. 실제 어댑터의 유니크 제약을 흉내 내 중복을 접는다. */
final class InMemoryAnalyticsEventRepository implements AnalyticsEventRepository {

    private final List<AnalyticsEvent> stored = new ArrayList<>();
    private final Set<UUID> seenClientEventIds = new HashSet<>();

    @Override
    public int saveNew(List<AnalyticsEvent> events) {
        int saved = 0;
        for (AnalyticsEvent event : events) {
            if (seenClientEventIds.add(event.clientEventId())) {
                stored.add(event);
                saved++;
            }
        }
        return saved;
    }

    List<AnalyticsEvent> stored() {
        return List.copyOf(stored);
    }
}
