package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 모임장을 넘긴다 — 두 줄의 자리를 한 트랜잭션에서 바꾼다. 모임장은 늘 한 명이라 먼저 내리고 나중에 올린다. */
@RequiredArgsConstructor
public class TransferTeamOwnership {

    private final Teams teams;
    private final TeamEvents events;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 삭제 대기다(410)
     * @throws TeamMemberNotFoundException 넘겨받을 사람이 멤버이 아니다(404)
     * @throws InvalidTeamException 자기 자신에게 넘기려 했다(400)
     */
    public void transfer(UUID userId, UUID teamId, UUID newOwnerId) {
        Instant now = clock.instant();
        teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    locked.requireNotPendingDelete();
                    if (userId.equals(newOwnerId)) {
                        throw new InvalidTeamException(InvalidTeamException.Reason.TARGET_IS_OWNER);
                    }
                    if (locked.roleOf(newOwnerId).isEmpty()) {
                        throw new TeamMemberNotFoundException(teamId, newOwnerId);
                    }
                    locked.changeRole(userId, TeamRole.MEMBER);
                    locked.changeRole(newOwnerId, TeamRole.OWNER);
                    events.ownerChanged(locked.team(), newOwnerId, now);
                    return newOwnerId;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
