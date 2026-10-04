package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 일정을 만들거나 모임 일정 목록을 볼 수 없는 모임이다. 일정 모듈은 모임 모듈의 예외를 볼 수 없어 따로 두고, 응답은 모임 쪽과
 * 같은 코드로 낸다 — 팀원이 아니면 404 {@code TEAM_NOT_FOUND}, 끝났거나 삭제 대기면 410 {@code TEAM_ENDED}.
 */
public class TeamUnavailableException extends DomainException {

    private final Reason reason;

    public enum Reason {
        /** 팀원이 아니거나, 모임이 없거나, 삭제 대기 중인 모임의 팀원이다 — 있는지도 알려 주지 않는다. */
        NOT_FOUND,
        /** 진행 중이 아니다(끝남·삭제 대기). */
        ENDED
    }

    public TeamUnavailableException(UUID teamId, Reason reason) {
        super("team " + teamId + " is unavailable for team schedules: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
