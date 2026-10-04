package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임의 앞으로 일정 하나 — 모임 삭제를 막고, 끝나는 날을 앞당기지 못하게 한다.
 *
 * @param startAt 다음 회차(지금 진행 중이면 그 회차)의 시작. 반복하지 않으면 일정의 시작
 * @param endsAt 마지막 회차가 끝나는 때. 끝없는 반복이면 비어 있다({@link #isEndless})
 */
public record UpcomingSchedule(UUID scheduleId, String title, Instant startAt, UUID ownerId, Instant endsAt) {

    public boolean isEndless() {
        return endsAt == null;
    }
}
