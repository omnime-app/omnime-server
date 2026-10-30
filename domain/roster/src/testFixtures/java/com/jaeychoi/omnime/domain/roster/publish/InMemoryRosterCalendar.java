package com.jaeychoi.omnime.domain.roster.publish;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 근무 캘린더 대역 — 만든 근무 일정과 지운 것을 들고 있다. 모임을 떠난 사람({@link #leftTeam})에게는 만들지 않는다. */
public class InMemoryRosterCalendar implements RosterCalendar {

    /** 살아 있는 근무 일정. */
    public final Map<UUID, ShiftEntry> live = new LinkedHashMap<>();

    /** 지움 표시한 근무 일정. */
    public final Map<UUID, ShiftEntry> removed = new LinkedHashMap<>();

    /** 모임을 떠나 근무 일정을 만들 수 없는 사람. */
    public final Set<UUID> leftTeam = new HashSet<>();

    @Override
    public synchronized Optional<UUID> create(ShiftEntry entry) {
        if (leftTeam.contains(entry.userId())) {
            return Optional.empty();
        }
        UUID id = UUID.randomUUID();
        live.put(id, entry);
        return Optional.of(id);
    }

    /** 미리 알림을 덮지 않는 맞추기면 멤버가 바꿔 둔 알림(지금 일정의 것)을 지킨다. */
    @Override
    public synchronized boolean update(UUID scheduleId, ShiftEntry entry, boolean withReminders) {
        ShiftEntry before = live.get(scheduleId);
        if (before == null) {
            return false;
        }
        live.put(
                scheduleId,
                withReminders
                        ? entry
                        : new ShiftEntry(
                                entry.rosterId(),
                                entry.teamId(),
                                entry.userId(),
                                entry.title(),
                                entry.startAt(),
                                entry.endAt(),
                                entry.timezone(),
                                entry.location(),
                                entry.notes(),
                                before.reminderMinutesBefore()));
        return true;
    }

    @Override
    public synchronized boolean isAlive(UUID scheduleId) {
        return live.containsKey(scheduleId);
    }

    @Override
    public synchronized boolean remove(UUID scheduleId, UUID by) {
        ShiftEntry entry = live.remove(scheduleId);
        if (entry != null) {
            removed.put(scheduleId, entry);
            return true;
        }
        return false;
    }

    /** 멤버가 자기 근무의 알림을 바꾼다(앱의 자기 알림 바꾸기). */
    public synchronized void changeOwnReminders(UUID scheduleId, List<Integer> reminders) {
        ShiftEntry entry = live.get(scheduleId);
        live.put(
                scheduleId,
                new ShiftEntry(
                        entry.rosterId(),
                        entry.teamId(),
                        entry.userId(),
                        entry.title(),
                        entry.startAt(),
                        entry.endAt(),
                        entry.timezone(),
                        entry.location(),
                        entry.notes(),
                        reminders));
    }

    @Override
    public synchronized int removeAll(UUID rosterId, UUID by) {
        List<UUID> ids = live.entrySet().stream()
                .filter(entry -> entry.getValue().rosterId().equals(rosterId))
                .map(Map.Entry::getKey)
                .toList();
        ids.forEach(id -> remove(id, by));
        return ids.size();
    }

    /** 이 사람의 살아 있는 근무 일정. */
    public synchronized List<ShiftEntry> of(UUID userId) {
        return live.values().stream()
                .filter(entry -> entry.userId().equals(userId))
                .toList();
    }
}
