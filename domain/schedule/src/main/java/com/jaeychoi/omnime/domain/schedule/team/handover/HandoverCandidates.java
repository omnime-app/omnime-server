package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 모임을 나가는 사람이 만든 앞으로 일정 하나와 관리자 후보.
 *
 * @param candidates 그 일정의 참여자, 들어온 차례. 비어 있지 않다 — 참여자가 없는 앞으로 일정은 고를 것이 없고 나가면 지워진다
 */
public record HandoverCandidates(UUID scheduleId, String title, Instant startAt, List<UUID> candidates) {

    public HandoverCandidates {
        candidates = List.copyOf(candidates);
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("a handover needs at least one candidate");
        }
    }
}
