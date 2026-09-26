package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;

/** 체크 대역. 기간은 멤버 대역이 멤버를 바꿀 때 적은 것을 읽는다 — 실제 저장소와 같다. */
public final class InMemoryTogetherLedger implements TogetherLedger {

    private record Key(UUID scheduleId, LocalDate date) {}

    private final InMemoryScheduleMembers members;
    private final Map<Key, LinkedHashMap<UUID, Instant>> checks = new HashMap<>();

    public InMemoryTogetherLedger(InMemoryScheduleMembers members) {
        this.members = members;
    }

    @Override
    public void check(UUID scheduleId, LocalDate occurredOn, UUID userId, Instant at) {
        checks.computeIfAbsent(new Key(scheduleId, occurredOn), key -> new LinkedHashMap<>())
                .putIfAbsent(userId, at);
    }

    @Override
    public void uncheck(UUID scheduleId, LocalDate occurredOn, UUID userId) {
        LinkedHashMap<UUID, Instant> users = checks.get(new Key(scheduleId, occurredOn));
        if (users != null) {
            users.remove(userId);
        }
    }

    @Override
    public Map<UUID, Map<LocalDate, List<UUID>>> checksIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        Map<UUID, Map<LocalDate, List<UUID>>> found = new HashMap<>();
        checks.forEach((key, users) -> {
            if (scheduleIds.contains(key.scheduleId())
                    && !key.date().isBefore(from)
                    && !key.date().isAfter(to)
                    && !users.isEmpty()) {
                found.computeIfAbsent(key.scheduleId(), id -> new HashMap<>())
                        .put(key.date(), new ArrayList<>(users.keySet()));
            }
        });
        return found;
    }

    @Override
    public Map<UUID, UUID> ownersOfSchedulesWithOpenPeriods() {
        Map<UUID, UUID> found = new HashMap<>();
        members.periods.forEach((scheduleId, list) -> {
            if (list.stream().anyMatch(period -> period.to() == null)) {
                members.ownerOf(scheduleId).ifPresent(owner -> found.put(scheduleId, owner));
            }
        });
        return found;
    }

    @Override
    public Map<UUID, List<CheckPeriod>> periodsOf(Collection<UUID> scheduleIds) {
        Map<UUID, List<CheckPeriod>> found = new HashMap<>();
        scheduleIds.forEach(id -> {
            List<CheckPeriod> list = members.periods.get(id);
            if (list != null && !list.isEmpty()) {
                found.put(id, List.copyOf(list));
            }
        });
        return found;
    }
}
