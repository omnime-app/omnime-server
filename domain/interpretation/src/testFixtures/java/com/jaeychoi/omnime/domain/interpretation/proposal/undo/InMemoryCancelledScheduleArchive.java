package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;

/**
 * 시험용 사본 보관소. 사본은 {@code "copy:<id>"}이고, 되살리면 새 id를 내며 무엇을 되살렸는지 붙잡아 둔다.
 * {@link #forget}으로 사본을 뜰 수 없는 일정(이미 지워진 것)을 흉내 낸다.
 */
public final class InMemoryCancelledScheduleArchive implements CancelledScheduleArchive {

    private final Set<UUID> gone = new HashSet<>();
    private final List<CancelledSchedule> restored = new ArrayList<>();
    private int failuresLeft;

    @Override
    public CancelledSchedule copyOf(UUID userId, UUID scheduleId) {
        if (gone.contains(scheduleId)) {
            throw new ScheduleTargetGoneException(scheduleId, new IllegalStateException("deleted"));
        }
        return new CancelledSchedule(scheduleId, "copy:" + scheduleId);
    }

    @Override
    public UUID restore(UUID userId, CancelledSchedule cancelled) {
        if (failuresLeft > 0) {
            failuresLeft--;
            throw new IllegalStateException("could not restore " + cancelled.scheduleId());
        }
        restored.add(cancelled);
        return UUID.randomUUID();
    }

    public void forget(UUID scheduleId) {
        gone.add(scheduleId);
    }

    /** 다음 {@code count}번의 되살리기를 실패시킨다. */
    public void failNext(int count) {
        failuresLeft = count;
    }

    public List<CancelledSchedule> restored() {
        return List.copyOf(restored);
    }
}
