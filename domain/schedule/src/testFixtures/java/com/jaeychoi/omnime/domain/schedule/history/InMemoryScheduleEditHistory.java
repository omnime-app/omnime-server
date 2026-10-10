package com.jaeychoi.omnime.domain.schedule.history;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/** 수정 기록의 시험용 저장소. 차례는 실제 저장소와 같다 — 시각 → id 거꾸로. */
public final class InMemoryScheduleEditHistory implements ScheduleEditHistory {

    private static final Comparator<ScheduleEditEntry> NEWEST_FIRST = Comparator.comparing(ScheduleEditEntry::at)
            .thenComparing(ScheduleEditEntry::id)
            .reversed();

    private final List<ScheduleEditEntry> entries = new ArrayList<>();

    @Override
    public void append(ScheduleEditEntry entry) {
        entries.add(entry);
    }

    @Override
    public List<ScheduleEditEntry> newestFirst(UUID scheduleId, ScheduleEditCursor before, int limit) {
        return entries.stream()
                .filter(entry -> entry.scheduleId().equals(scheduleId))
                .filter(entry -> before == null || olderThan(entry, before))
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    @Override
    public void copy(UUID fromScheduleId, UUID toScheduleId) {
        List.copyOf(entries).stream()
                .filter(entry -> entry.scheduleId().equals(fromScheduleId))
                .forEach(entry -> entries.add(new ScheduleEditEntry(
                        UuidV7.generate(), toScheduleId, entry.editorId(), entry.kind(), entry.at(), entry.changes())));
    }

    /** 일정을 지웠다 — 실제 저장소에서는 외래 키가 한다. */
    public void deleteSchedule(UUID scheduleId) {
        entries.removeIf(entry -> entry.scheduleId().equals(scheduleId));
    }

    /** 한 일정의 기록, 새것부터. */
    public List<ScheduleEditEntry> of(UUID scheduleId) {
        return newestFirst(scheduleId, null, Integer.MAX_VALUE);
    }

    private static boolean olderThan(ScheduleEditEntry entry, ScheduleEditCursor cursor) {
        int byTime = entry.at().compareTo(cursor.at());
        return byTime < 0 || (byTime == 0 && entry.id().compareTo(cursor.id()) < 0);
    }
}
