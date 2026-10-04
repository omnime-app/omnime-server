package com.jaeychoi.omnime.domain.schedule.team.create;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모임 일정 만들기 입력이 규칙에 맞지 않는다(400). 화면이 칸마다 다르게 알리도록 까닭을 가른다. */
public class InvalidTeamScheduleException extends DomainException {

    private final Reason reason;

    public enum Reason {
        /** 성격을 고르지 않았다. */
        CATEGORY_TYPE_MISSING,
        /** 고른 팀원으로 보내면서 아무도 고르지 않았다. */
        TARGETS_EMPTY,
        /** 고른 사람 중 지금 팀원이 아닌 사람이 있다. */
        TARGET_NOT_A_MEMBER,
        /** 만든 사람 자신을 골랐다. */
        TARGET_IS_CREATOR
    }

    public InvalidTeamScheduleException(UUID teamId, Reason reason) {
        super("invalid team schedule for team " + teamId + ": " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
