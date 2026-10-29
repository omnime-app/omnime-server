package com.jaeychoi.omnime.domain.team.manage;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임장 말고 멤버가 있거나 기다리는 가입 신청이 있다 — 나만 있는 모임일 때만 지우는 삭제({@code DeleteTeam#deleteIfAlone})가 아무것도
 * 쓰지 않고 던진다. Omni가 바로 만든 모임의 되돌리기가 이 길이다: 그사이 누가 들었으면 지우는 일이 그 사람에게 닿는다.
 */
public class TeamNotAloneException extends DomainException {

    public TeamNotAloneException(UUID teamId) {
        super("team " + teamId + " has other people now");
    }
}
