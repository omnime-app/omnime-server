package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** 주인을 모르는 일정(멤버 대역에 없는 일정)은 이름 없는 주인의 체크로 적는다 — 완료를 읽는 데는 누구의 것인지가 쓰이지 않는다. */
    @Override
    public void checkAsOwner(UUID scheduleId, LocalDate occurredOn, Instant at) {
        check(scheduleId, occurredOn, members.ownerOf(scheduleId).orElse(UNKNOWN_OWNER), at);
    }

    private static final UUID UNKNOWN_OWNER = new UUID(0, 0);

    @Override
    public void uncheckAll(UUID scheduleId, LocalDate occurredOn) {
        checks.remove(new Key(scheduleId, occurredOn));
    }

    @Override
    public Map<UUID, Map<LocalDate, List<UUID>>> checksSince(Collection<UUID> scheduleIds, LocalDate from) {
        return checksIn(scheduleIds, from == null ? LocalDate.MIN : from, LocalDate.MAX);
    }

    @Override
    public Set<UUID> checkedAmong(Collection<UUID> scheduleIds) {
        Set<UUID> found = new HashSet<>();
        checks.forEach((key, users) -> {
            if (scheduleIds.contains(key.scheduleId()) && !users.isEmpty()) {
                found.add(key.scheduleId());
            }
        });
        return found;
    }

    /** 날짜가 {@code fromDate}이거나 뒤인 체크를 다른 일정으로 옮긴다. 계열 쪼개기의 대역이 쓴다. */
    public void moveFrom(UUID from, LocalDate fromDate, UUID to) {
        List<Key> moving = checks.keySet().stream()
                .filter(key -> key.scheduleId().equals(from) && !key.date().isBefore(fromDate))
                .toList();
        moving.forEach(key -> checks.put(new Key(to, key.date()), checks.remove(key)));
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
