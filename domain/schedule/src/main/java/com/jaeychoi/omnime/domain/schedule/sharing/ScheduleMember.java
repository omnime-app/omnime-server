package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 일정에 함께하는 사람 하나(소유자 제외). 카테고리와 알림은 <b>이 사람의 것</b>이다 — 카테고리는 사람마다 자기 것이라
 * 소유자의 것을 보여 줄 수 없고, 알림은 받는 사람이 정한다.
 *
 * @param categoryId 이 사람의 카테고리. 비어 있으면 카테고리 없음
 */
public record ScheduleMember(
        UUID scheduleId,
        UUID userId,
        ScheduleRole role,
        UUID categoryId,
        List<Integer> reminderMinutesBeforeList,
        Instant joinedAt) {

    public ScheduleMember {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
    }
}
