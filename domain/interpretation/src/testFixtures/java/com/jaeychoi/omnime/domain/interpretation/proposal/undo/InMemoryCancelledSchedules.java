package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;

/**
 * 시험용 지운 일정 기록. 일정째 기록만 내고, 되살리면 같은 id를 돌려주며 무엇을 되살렸는지 붙잡아 둔다.
 * {@link #forget}으로 기록할 수 없는 일정(이미 지워진 것)을 흉내 낸다.
 */
public final class InMemoryCancelledSchedules implements CancelledSchedules {

    private final Set<UUID> gone = new HashSet<>();
    private final List<CancelledSchedule> restored = new ArrayList<>();
    private int failuresLeft;

    @Override
    public CancelledSchedule recordOf(UUID userId, UUID scheduleId) {
        if (gone.contains(scheduleId)) {
            throw new ScheduleTargetGoneException(scheduleId, new IllegalStateException("deleted"));
        }
        return CancelledSchedule.whole(scheduleId);
    }

    @Override
    public UUID restore(UUID userId, CancelledSchedule cancelled) {
        if (failuresLeft > 0) {
            failuresLeft--;
            throw new IllegalStateException("could not restore " + cancelled.scheduleId());
        }
        restored.add(cancelled);
        return cancelled.scheduleId();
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
