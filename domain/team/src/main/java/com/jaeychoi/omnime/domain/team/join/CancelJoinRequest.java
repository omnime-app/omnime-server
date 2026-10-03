package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 신청한 사람이 자기 가입 신청을 취소한다. 못 들어오는 사람으로 적지 않는다 — 다시 신청할 수 있다. */
@RequiredArgsConstructor
public class CancelJoinRequest {

    private final Teams teams;
    private final Clock clock;

    /**
     * @throws TeamJoinRequestNotFoundException 내 신청이 아니다(404)
     * @throws TeamJoinRequestDecidedException 그 신청이 이미 정해졌다(409)
     */
    public void cancel(UUID userId, UUID requestId) {
        TeamJoinRequest found = teams.findRequest(requestId)
                .filter(request -> request.userId().equals(userId))
                .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId));
        Instant now = clock.instant();
        teams.locked(found.teamId(), List.of(userId), locked -> {
                    TeamJoinRequest request = locked.request(requestId)
                            .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId))
                            .requirePending();
                    return locked.decide(request.id(), JoinRequestStatus.CANCELED, userId, now);
                })
                .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId));
    }
}
