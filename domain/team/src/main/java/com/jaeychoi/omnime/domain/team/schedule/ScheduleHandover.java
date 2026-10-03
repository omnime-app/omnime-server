package com.jaeychoi.omnime.domain.team.schedule;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 나가는 사람이 만든 앞으로 일정 중 관리자를 골라야 하는 것 하나와 그 후보.
 *
 * @param candidates 관리자로 고를 수 있는 사람 — 그 일정의 참여자
 */
public record ScheduleHandover(UUID scheduleId, String title, Instant startAt, List<UUID> candidates) {

    public ScheduleHandover {
        candidates = List.copyOf(candidates);
    }

    public boolean accepts(UUID manager) {
        return manager != null && candidates.contains(manager);
    }
}
