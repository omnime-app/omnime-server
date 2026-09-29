package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 요청마다의 보기 답을 메모리에 둔다. 몇 번에 나눠 읽었는지도 센다 — 대화 한 페이지는 한 번이어야 한다. */
public class InMemoryCalendarViews implements CalendarViewRepository {

    private final Map<UUID, CalendarViewAnswer> stored = new ConcurrentHashMap<>();
    private final List<Collection<UUID>> reads = new ArrayList<>();

    @Override
    public void save(UUID jobId, CalendarViewAnswer answer) {
        stored.put(jobId, answer);
    }

    @Override
    public boolean answered(UUID jobId) {
        return stored.containsKey(jobId);
    }

    @Override
    public synchronized Map<UUID, CalendarViewAnswer> findByJobIds(Collection<UUID> jobIds) {
        reads.add(List.copyOf(jobIds));
        return jobIds.stream().filter(stored::containsKey).distinct().collect(Collectors.toMap(id -> id, stored::get));
    }

    public CalendarViewAnswer of(UUID jobId) {
        return stored.get(jobId);
    }

    public synchronized List<Collection<UUID>> reads() {
        return List.copyOf(reads);
    }
}
