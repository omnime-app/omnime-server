package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 겹침 확인의 답.
 *
 * @param conflicts 겹치는 내 일정, 시작 순. {@link FindScheduleConflicts#MAX_CONFLICTS}개까지
 * @param checkedUntil 실제로 확인한 끝 — 반복이면 반복 끝과 상한(회차 조회와 같은 날 수) 중 이른 쪽, 반복하지 않으면 그 시간의 끝. 앱은
 *     "이때까지 봤어요"를 이것으로 말한다
 * @param truncated 더 있는데 잘랐다
 */
public record ScheduleConflicts(List<ScheduleConflict> conflicts, OffsetDateTime checkedUntil, boolean truncated) {

    public ScheduleConflicts {
        conflicts = List.copyOf(conflicts);
    }
}
