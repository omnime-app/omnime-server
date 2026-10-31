package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 시험용 근무 종료 알림 상태. 끝난 근무는 시험이 {@link #ended}로 심는다 — 어떤 근무가 끝났는지 고르는 규칙(시각·지움·고친 때·이미 기록)은
 * SQL이라 영속성 시험({@code ShiftOvertimeAsksPersistenceTest})이 지킨다. 여기서는 줄이 있으면 다시 고르지 않고, 끊기는 한 번만 된다.
 */
public final class InMemoryShiftOvertimeAsks implements ShiftOvertimeAsks {

    private record Key(UUID scheduleId, UUID userId) {}

    /** 줄 하나. */
    public record Row(Instant askedAt, ShiftOvertimeAnswer answer, Instant answeredAt) {}

    private final List<ShiftEnded> ended = new ArrayList<>();
    private final Map<Key, Row> rows = new HashMap<>();

    /** 이 근무가 끝났다고 심는다. */
    public void ended(ShiftEnded shift) {
        ended.add(shift);
    }

    @Override
    public List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit) {
        return ended.stream()
                .filter(shift -> !rows.containsKey(new Key(shift.scheduleId(), shift.userId())))
                .filter(shift -> after == null || shift.scheduleId().compareTo(after) > 0)
                .sorted(Comparator.comparing(ShiftEnded::scheduleId))
                .limit(limit)
                .toList();
    }

    @Override
    public boolean claim(UUID scheduleId, UUID userId, Instant at) {
        return rows.putIfAbsent(new Key(scheduleId, userId), new Row(at, null, null)) == null;
    }

    @Override
    public void answer(UUID scheduleId, UUID userId, ShiftOvertimeAnswer answer, Instant at) {
        rows.merge(
                new Key(scheduleId, userId),
                new Row(null, answer, at),
                (current, answered) -> new Row(current.askedAt(), answer, at));
    }

    public Row rowOf(UUID scheduleId, UUID userId) {
        return rows.get(new Key(scheduleId, userId));
    }
}
