package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 끝났거나 삭제 대기인 모임이라 이 일을 할 수 없다(410). 들어가기·신청·초대 새로 만들기·고치기가 여기 걸린다. */
public class TeamEndedException extends DomainException {

    public TeamEndedException(UUID teamId, TeamStatus status) {
        super("team " + teamId + " is " + status);
    }
}
