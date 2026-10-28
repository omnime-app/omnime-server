package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.util.UUID;

/**
 * 제안으로 지운 일정 하나. 되돌리기가 이것으로 일정을 되살린다.
 *
 * <p>{@code copy}는 "이번 회차만" 지운 것의 회차 사본이고 이 모듈이 읽지 않는 덩어리다 — 회차 예외의 모양은 {@code domain:schedule}의
 * 것이라 {@link CancelledSchedules}를 채우는 쪽이 담고 되살린다. 사용자가 쓴 글이 들어 있어 저장할 때 봉인한다. 일정째 지운 것은
 * 지움 표시라 비어 있다 — 같은 id로 되살린다.
 */
public record CancelledSchedule(UUID scheduleId, String copy) {

    public CancelledSchedule {
        if (scheduleId == null || (copy != null && copy.isBlank())) {
            throw new IllegalArgumentException("a cancelled schedule needs its id, and a copy is never blank");
        }
    }

    /** 일정째 지웠다(지움 표시). */
    public static CancelledSchedule whole(UUID scheduleId) {
        return new CancelledSchedule(scheduleId, null);
    }
}
