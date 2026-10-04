package com.jaeychoi.omnime.domain.team.invite;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 초대를 끈다. 행은 남는다 — 새 초대를 만들면 같은 행이 다시 켜진다. 이미 꺼져 있어도 성공이다. */
@RequiredArgsConstructor
public class RevokeTeamInvite {

    private final Teams teams;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     */
    public void revoke(UUID userId, UUID teamId) {
        Instant now = clock.instant();
        teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    locked.revokeInvite(now);
                    return true;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
