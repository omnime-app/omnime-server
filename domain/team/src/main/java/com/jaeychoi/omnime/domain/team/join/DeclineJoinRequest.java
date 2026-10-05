package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 가입 신청을 거절한다. 신청자는 신청에 쓴 회차와 지금 회차로는 다시 들어올 수 없다 — 모임장이 새 초대를 만들면 그것으로는
 * 들어올 수 있다.
 */
@RequiredArgsConstructor
public class DeclineJoinRequest {

    private final Teams teams;
    private final TeamEvents events;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamJoinRequestNotFoundException 이 모임에 그 신청이 없다(404)
     * @throws TeamJoinRequestDecidedException 그 신청이 이미 정해졌다(409)
     */
    public void decline(UUID userId, UUID teamId, UUID requestId) {
        Instant now = clock.instant();
        teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    TeamJoinRequest request = locked.request(requestId)
                            .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId))
                            .requirePending();
                    locked.decide(requestId, JoinRequestStatus.DECLINED, userId, now);
                    locked.deny(request.userId(), request.inviteGeneration(), InviteDenialReason.DECLINED, now);
                    locked.invite()
                            .ifPresent(invite -> locked.deny(
                                    request.userId(), invite.generation(), InviteDenialReason.DECLINED, now));
                    events.joinDeclined(locked.team(), request);
                    return request;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
