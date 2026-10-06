package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.time.Instant;
import java.util.UUID;

/**
 * 물어본 사람 한 명(만든 사람 포함)과 그 답 상태.
 *
 * @param answeredAt 마지막으로 답한 때. 아직 고르지 않았으면 비어 있다
 */
public record TimePollMember(UUID userId, TimePollJoinedVia joinedVia, TimePollAnswer answer, Instant answeredAt) {

    public TimePollMember {
        if ((answer == TimePollAnswer.PENDING) != (answeredAt == null)) {
            throw new IllegalArgumentException("a member has answered exactly when the answer is not pending");
        }
    }

    public static TimePollMember asked(UUID userId, TimePollJoinedVia joinedVia) {
        return new TimePollMember(userId, joinedVia, TimePollAnswer.PENDING, null);
    }

    public boolean pending() {
        return answer == TimePollAnswer.PENDING;
    }
}
