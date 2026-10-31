package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/** 시험용 연장 기록. 읽기 범위는 실제 저장소와 같다 — 남긴 사람이 지금 그 일정의 주인이고 일정이 살아 있는 줄만. */
public final class InMemoryShiftOvertimes implements ShiftOvertimes {

    private record Key(UUID scheduleId, UUID userId) {}

    private final Map<Key, ShiftOvertime> rows = new HashMap<>();
    private final Map<Key, Instant> recorded = new HashMap<>();
    private final ScheduleRepository schedules;

    public InMemoryShiftOvertimes(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    @Override
    public Map<UUID, ShiftOvertime> mineOf(UUID userId, Collection<UUID> scheduleIds) {
        Map<UUID, ShiftOvertime> found = new HashMap<>();
        for (UUID scheduleId : scheduleIds) {
            find(scheduleId, userId).ifPresent(overtime -> found.put(scheduleId, overtime));
        }
        return found;
    }

    @Override
    public Optional<ShiftOvertime> find(UUID scheduleId, UUID userId) {
        ShiftOvertime row = rows.get(new Key(scheduleId, userId));
        if (row == null || schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(row);
    }

    @Override
    public Optional<Instant> recordedAt(UUID scheduleId, UUID userId) {
        return find(scheduleId, userId).map(found -> recorded.get(new Key(scheduleId, userId)));
    }

    @Override
    public void put(UUID scheduleId, UUID userId, ShiftOvertime overtime, Instant at) {
        rows.put(new Key(scheduleId, userId), overtime);
        recorded.put(new Key(scheduleId, userId), at);
    }

    @Override
    public boolean remove(UUID scheduleId, UUID userId) {
        return rows.remove(new Key(scheduleId, userId)) != null;
    }

    @Override
    public List<RemovedShiftOvertime> removeAll(UUID scheduleId) {
        List<RemovedShiftOvertime> removed = new ArrayList<>();
        rows.entrySet().removeIf(row -> {
            if (!row.getKey().scheduleId().equals(scheduleId)) {
                return false;
            }
            removed.add(new RemovedShiftOvertime(
                    row.getKey().userId(), row.getValue().minutes()));
            return true;
        });
        return removed;
    }

    /** 남은 줄 수 — 읽기 범위와 상관없이 표에 있는 것. */
    public int size() {
        return rows.size();
    }
}
